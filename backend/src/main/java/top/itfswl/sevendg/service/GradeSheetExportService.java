package top.itfswl.sevendg.service;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GradeSheetExportService {
    private final SiteAssetService assets;
    public record SheetRequest(String title, List<String> headers, List<List<Object>> rows) {}

    public byte[] export(SheetRequest request) throws IOException {
        if (request.headers() == null || request.headers().isEmpty() || request.headers().size() > 40
                || request.rows() == null || request.rows().size() > 5000) {
            throw new IllegalArgumentException("成绩单最多支持 40 列、5000 行");
        }
        for (var row : request.rows()) {
            if (row == null || row.size() != request.headers().size()) {
                throw new IllegalArgumentException("表格列数不一致");
            }
            for (Object value : row) {
                if (value != null && (!(value instanceof String || value instanceof Number) || value.toString().length() > 2000)) {
                    throw new IllegalArgumentException("表格内容格式不正确或文字过长");
                }
            }
        }
        if (request.headers().stream().anyMatch(h -> h == null || h.length() > 80)) {
            throw new IllegalArgumentException("列标题过长");
        }
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("成绩排名表");
            sheet.setFitToPage(true);
            sheet.getPrintSetup().setLandscape(true);
            sheet.getPrintSetup().setPaperSize(PrintSetup.A4_PAPERSIZE);
            sheet.getPrintSetup().setFitWidth((short) 1);
            sheet.getPrintSetup().setFitHeight((short) 0);
            sheet.setMargin(Sheet.LeftMargin, .3);
            sheet.setMargin(Sheet.RightMargin, .3);
            sheet.setMargin(Sheet.TopMargin, .4);
            sheet.setMargin(Sheet.BottomMargin, .4);
            sheet.setRepeatingRows(new CellRangeAddress(0, 0, -1, -1));
            sheet.createFreezePane(1, 1);
            sheet.setDisplayGridlines(false);
            sheet.setAutobreaks(false);
            sheet.getHeader().setCenter(request.title() == null ? "成绩排名表" : request.title().replace('&', ' ').substring(0, Math.min(request.title().length(), 100)));
            sheet.getFooter().setLeft("7DG成绩分析中心");
            sheet.getFooter().setRight("第 &P / &N 页");
            CellStyle body = book.createCellStyle();
            body.setAlignment(HorizontalAlignment.CENTER);
            body.setVerticalAlignment(VerticalAlignment.CENTER);
            body.setBorderBottom(BorderStyle.HAIR);
            body.setWrapText(true);
            Font font = book.createFont();
            font.setFontName("Microsoft YaHei");
            font.setFontHeightInPoints((short) 10);
            body.setFont(font);
            CellStyle heading = book.createCellStyle();
            heading.cloneStyleFrom(body);
            heading.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            heading.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Font bold = book.createFont();
            bold.setBold(true);
            bold.setFontName("Microsoft YaHei");
            heading.setFont(bold);
            var header = sheet.createRow(0);
            header.setHeightInPoints(34);
            for (int c = 0; c < request.headers().size(); c++) {
                var cell = header.createCell(c);
                cell.setCellValue(request.headers().get(c));
                cell.setCellStyle(heading);
                sheet.setColumnWidth(c, (c == 3 ? 24 : c < 3 ? 15 : 12) * 256);
            }
            for (int r = 0; r < request.rows().size(); r++) {
                var row = sheet.createRow(r + 1);
                row.setHeightInPoints(25);
                for (int c = 0; c < request.headers().size(); c++) {
                    Object value = request.rows().get(r).get(c);
                    var cell = row.createCell(c);
                    // String values (including student codes and leading '=') must stay literal text.
                    if (value instanceof Number number) cell.setCellValue(number.doubleValue());
                    else cell.setCellValue(value == null ? "-" : value.toString());
                    cell.setCellStyle(body);
                }
            }
            var asset = assets.find("watermark");
            byte[] imageBytes = asset.isPresent() ? asset.get().getImageData() : defaultWatermark();
            if (imageBytes != null && !request.rows().isEmpty()) {
                BufferedImage original = ImageIO.read(new ByteArrayInputStream(imageBytes));
                BufferedImage faded = new BufferedImage(600, 220, BufferedImage.TYPE_INT_ARGB);
                var g = faded.createGraphics();
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, .13f));
                double scale = Math.min(580.0 / original.getWidth(), 200.0 / original.getHeight());
                int w = (int) (original.getWidth() * scale), h = (int) (original.getHeight() * scale);
                g.drawImage(original, (600 - w) / 2, (220 - h) / 2, w, h, null);
                g.dispose();
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                ImageIO.write(faded, "png", png);
                int picture = book.addPicture(png.toByteArray(), Workbook.PICTURE_TYPE_PNG);
                var drawing = sheet.createDrawingPatriarch();
                // Repeat the embedded transparent watermark on each explicitly paginated print section.
                for (int start = 1; start <= request.rows().size(); start += 20) {
                    int end = Math.min(start + 20, request.rows().size() + 1);
                    if (end <= request.rows().size()) sheet.setRowBreak(end - 1);
                    var anchor = book.getCreationHelper().createClientAnchor();
                    anchor.setCol1(0);
                    anchor.setCol2(request.headers().size());
                    anchor.setRow1(start + Math.max(0, (end - start - 6) / 2));
                    anchor.setRow2(Math.min(end, anchor.getRow1() + 6));
                    anchor.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);
                    drawing.createPicture(anchor, picture);
                }
            }
            sheet.setAutoFilter(new CellRangeAddress(0, request.rows().size(), 0, request.headers().size() - 1));
            book.setPrintArea(0, 0, request.headers().size() - 1, 0, request.rows().size());
            book.write(out);
            return out.toByteArray();
        }
    }

    private byte[] defaultWatermark() throws IOException {
        BufferedImage image = new BufferedImage(600, 220, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(new Color(20, 45, 60, 58));
        graphics.setFont(new java.awt.Font("Microsoft YaHei", java.awt.Font.PLAIN, 28));
        graphics.rotate(Math.toRadians(-25), 300, 110);
        String label = "7DG成绩分析中心";
        int width = graphics.getFontMetrics().stringWidth(label);
        graphics.drawString(label, (600 - width) / 2, 120);
        graphics.dispose();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }
}
