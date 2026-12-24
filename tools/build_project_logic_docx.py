from pathlib import Path
import re

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK, WD_LINE_SPACING
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Inches, Pt, RGBColor


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "PROJECT_LOGIC.md"
OUTPUT = ROOT / "7DG项目逻辑说明.docx"


def set_cell_shading(cell, fill):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = tc_pr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        tc_pr.append(shd)
    shd.set(qn("w:fill"), fill)


def set_cell_margins(cell, top=100, start=120, bottom=100, end=120):
    tc = cell._tc
    tc_pr = tc.get_or_add_tcPr()
    tc_mar = tc_pr.first_child_found_in("w:tcMar")
    if tc_mar is None:
        tc_mar = OxmlElement("w:tcMar")
        tc_pr.append(tc_mar)
    for name, value in (("top", top), ("start", start), ("bottom", bottom), ("end", end)):
        node = tc_mar.find(qn(f"w:{name}"))
        if node is None:
            node = OxmlElement(f"w:{name}")
            tc_mar.append(node)
        node.set(qn("w:w"), str(value))
        node.set(qn("w:type"), "dxa")


def set_table_borders(table, color="D9D9D9", size="6"):
    tbl_pr = table._tbl.tblPr
    borders = tbl_pr.first_child_found_in("w:tblBorders")
    if borders is None:
        borders = OxmlElement("w:tblBorders")
        tbl_pr.append(borders)
    for edge in ("top", "left", "bottom", "right", "insideH", "insideV"):
        tag = borders.find(qn(f"w:{edge}"))
        if tag is None:
            tag = OxmlElement(f"w:{edge}")
            borders.append(tag)
        tag.set(qn("w:val"), "single")
        tag.set(qn("w:sz"), size)
        tag.set(qn("w:color"), color)


def set_repeat_header(row):
    tr_pr = row._tr.get_or_add_trPr()
    tbl_header = OxmlElement("w:tblHeader")
    tbl_header.set(qn("w:val"), "true")
    tr_pr.append(tbl_header)


def keep_with_next(paragraph):
    paragraph.paragraph_format.keep_with_next = True


def add_field(paragraph, instruction):
    run = paragraph.add_run()
    begin = OxmlElement("w:fldChar")
    begin.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = instruction
    separate = OxmlElement("w:fldChar")
    separate.set(qn("w:fldCharType"), "separate")
    text = OxmlElement("w:t")
    text.text = "目录将在 Word 中自动更新"
    separate.append(text)
    end = OxmlElement("w:fldChar")
    end.set(qn("w:fldCharType"), "end")
    run._r.extend([begin, instr, separate, end])


def add_inline(paragraph, text, bold=False, italic=False, color=None):
    parts = re.split(r"(`[^`]+`|\*\*[^*]+\*\*)", text)
    for part in parts:
        if not part:
            continue
        is_code = part.startswith("`") and part.endswith("`")
        is_bold = part.startswith("**") and part.endswith("**")
        value = part[1:-1] if is_code else part[2:-2] if is_bold else part
        run = paragraph.add_run(value)
        run.bold = bold or is_bold
        run.italic = italic
        if color:
            run.font.color.rgb = RGBColor.from_string(color)
        if is_code:
            run.font.name = "Arial Unicode MS"
            run._element.rPr.rFonts.set(qn("w:eastAsia"), "Arial Unicode MS")
            run.font.size = Pt(9.5)
            run.font.color.rgb = RGBColor(55, 65, 81)


def configure_styles(doc):
    normal = doc.styles["Normal"]
    normal.font.name = "Arial Unicode MS"
    normal._element.rPr.rFonts.set(qn("w:eastAsia"), "Arial Unicode MS")
    normal.font.size = Pt(10.5)
    normal.font.color.rgb = RGBColor(31, 41, 55)
    normal.paragraph_format.space_after = Pt(6)
    normal.paragraph_format.line_spacing = 1.28

    title = doc.styles["Title"]
    title.font.name = "Arial Unicode MS"
    title._element.rPr.rFonts.set(qn("w:eastAsia"), "Arial Unicode MS")
    title.font.size = Pt(26)
    title.font.bold = True
    title.font.color.rgb = RGBColor(0, 0, 0)
    title.paragraph_format.space_after = Pt(18)
    title_p_pr = title._element.get_or_add_pPr()
    old_border = title_p_pr.find(qn("w:pBdr"))
    if old_border is not None:
        title_p_pr.remove(old_border)

    for style_name, size, before, after in (
        ("Heading 1", 17, 20, 8),
        ("Heading 2", 13, 14, 5),
        ("Heading 3", 11, 10, 4),
    ):
        style = doc.styles[style_name]
        style.font.name = "Arial Unicode MS"
        style._element.rPr.rFonts.set(qn("w:eastAsia"), "Arial Unicode MS")
        style.font.size = Pt(size)
        style.font.bold = True
        style.font.color.rgb = RGBColor(0, 0, 0)
        style.paragraph_format.space_before = Pt(before)
        style.paragraph_format.space_after = Pt(after)
        style.paragraph_format.keep_with_next = True

    for style_name in ("List Bullet", "List Number"):
        style = doc.styles[style_name]
        style.font.name = "Arial Unicode MS"
        style._element.rPr.rFonts.set(qn("w:eastAsia"), "Arial Unicode MS")
        style.font.size = Pt(10.5)
        style.paragraph_format.left_indent = Cm(0.65)
        style.paragraph_format.first_line_indent = Cm(-0.35)
        style.paragraph_format.space_after = Pt(3)


def add_cover(doc):
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(74)
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    run = p.add_run("7DG")
    run.font.name = "Arial Unicode MS"
    run.font.size = Pt(18)
    run.font.bold = True
    run.font.color.rgb = RGBColor(38, 88, 78)

    title = doc.add_paragraph(style="Title")
    title.alignment = WD_ALIGN_PARAGRAPH.CENTER
    title.add_run("成绩分析平台项目逻辑说明")

    subtitle = doc.add_paragraph()
    subtitle.alignment = WD_ALIGN_PARAGRAPH.CENTER
    subtitle.paragraph_format.space_after = Pt(40)
    run = subtitle.add_run("系统架构 业务流程 数据模型 接口与运维")
    run.font.size = Pt(13)
    run.font.color.rgb = RGBColor(75, 85, 99)

    doc.add_paragraph()
    for label, value in (
        ("版本日期", "2026 年 12 月 24 日"),
        ("适用对象", "项目维护者 后端与客户端开发者 部署运维人员"),
        ("依据范围", "当前工作区源码 数据库迁移与部署配置"),
    ):
        p = doc.add_paragraph()
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_after = Pt(8)
        r1 = p.add_run(label + "  ")
        r1.bold = True
        r1.font.color.rgb = RGBColor(38, 88, 78)
        p.add_run(value)

    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(55)
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    run = p.add_run("依据当前代码实现整理  不包含线上环境秘密值")
    run.font.size = Pt(9)
    run.font.color.rgb = RGBColor(107, 114, 128)
    doc.add_page_break()

    h = doc.add_paragraph("目录", style="Heading 1")
    h.alignment = WD_ALIGN_PARAGRAPH.CENTER
    toc_titles = [
        "文档结论与阅读方式", "项目组成", "总体架构与数据流", "身份认证与授权",
        "核心领域模型", "成绩同步逻辑", "成绩查询与趋势", "成绩通知",
        "小组管理与分析", "小题分与答题卡", "AI 学情分析", "AI 阅卷逻辑",
        "违纪量化管理", "用户与班级管理", "设置 站点文案和审计", "客户端逻辑",
        "API 清单", "运行与部署", "关键配置", "异常处理与一致性",
        "已知限制与风险", "建议的维护顺序", "源码导航", "术语说明",
    ]
    toc_table = doc.add_table(rows=12, cols=2)
    toc_table.autofit = True
    for idx, title_text in enumerate(toc_titles):
        row = idx % 12
        col = idx // 12
        cell = toc_table.cell(row, col)
        set_cell_margins(cell, top=80, start=150, bottom=80, end=150)
        p = cell.paragraphs[0]
        p.paragraph_format.space_after = Pt(0)
        number = p.add_run(f"{idx + 1:02d}  ")
        number.bold = True
        number.font.color.rgb = RGBColor(38, 88, 78)
        p.add_run(title_text)
    set_repeat_header(toc_table.rows[0])
    tbl_pr = toc_table._tbl.tblPr
    borders = OxmlElement("w:tblBorders")
    for edge in ("top", "left", "bottom", "right", "insideH", "insideV"):
        tag = OxmlElement(f"w:{edge}")
        tag.set(qn("w:val"), "nil")
        borders.append(tag)
    tbl_pr.append(borders)
    doc.add_page_break()


def parse_table(lines, index):
    rows = []
    while index < len(lines) and lines[index].strip().startswith("|"):
        row = [part.strip() for part in lines[index].strip().strip("|").split("|")]
        rows.append(row)
        index += 1
    if len(rows) >= 2 and all(re.fullmatch(r":?-{3,}:?", cell) for cell in rows[1]):
        rows.pop(1)
    return rows, index


def add_table(doc, rows):
    if not rows:
        return
    cols = max(len(row) for row in rows)
    table = doc.add_table(rows=len(rows), cols=cols)
    table.autofit = True
    set_table_borders(table)
    for r_idx, row in enumerate(rows):
        for c_idx in range(cols):
            cell = table.cell(r_idx, c_idx)
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            set_cell_margins(cell)
            if r_idx == 0:
                set_cell_shading(cell, "26584E")
            elif r_idx % 2 == 0:
                set_cell_shading(cell, "F1F6F4")
            p = cell.paragraphs[0]
            p.paragraph_format.space_after = Pt(0)
            p.paragraph_format.line_spacing = 1.1
            value = row[c_idx] if c_idx < len(row) else ""
            add_inline(p, value)
            for run in p.runs:
                run.font.size = Pt(9)
                if r_idx == 0:
                    run.bold = True
                    run.font.color.rgb = RGBColor(255, 255, 255)
    set_repeat_header(table.rows[0])
    doc.add_paragraph().paragraph_format.space_after = Pt(1)


def build():
    lines = SOURCE.read_text(encoding="utf-8").splitlines()
    doc = Document()
    section = doc.sections[0]
    section.page_width = Inches(8.5)
    section.page_height = Inches(11)
    section.top_margin = Cm(2.0)
    section.bottom_margin = Cm(1.8)
    section.left_margin = Cm(2.25)
    section.right_margin = Cm(2.25)
    section.header_distance = Cm(0.8)
    section.footer_distance = Cm(0.75)
    configure_styles(doc)

    header = section.header.paragraphs[0]
    header.text = "7DG 成绩分析平台  项目逻辑说明"
    header.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    for run in header.runs:
        run.font.size = Pt(8)
        run.font.color.rgb = RGBColor(107, 114, 128)

    footer = section.footer.paragraphs[0]
    footer.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = footer.add_run("第 ")
    r.font.size = Pt(8)
    add_field(footer, "PAGE")
    footer.add_run(" 页")
    for run in footer.runs:
        run.font.size = Pt(8)
        run.font.color.rgb = RGBColor(107, 114, 128)

    add_cover(doc)
    i = 0
    in_code = False
    code_lines = []
    skipped_title_metadata = False
    while i < len(lines):
        line = lines[i]
        stripped = line.strip()
        if stripped.startswith("```"):
            if not in_code:
                in_code = True
                code_lines = []
            else:
                p = doc.add_paragraph()
                p.paragraph_format.left_indent = Cm(0.35)
                p.paragraph_format.right_indent = Cm(0.35)
                p.paragraph_format.space_before = Pt(4)
                p.paragraph_format.space_after = Pt(8)
                p.paragraph_format.line_spacing = 1.0
                p_pr = p._p.get_or_add_pPr()
                shd = OxmlElement("w:shd")
                shd.set(qn("w:fill"), "F3F4F6")
                p_pr.append(shd)
                for idx, code_line in enumerate(code_lines):
                    if idx:
                        p.add_run().add_break()
                    run = p.add_run(code_line)
                    run.font.name = "Arial Unicode MS"
                    run._element.rPr.rFonts.set(qn("w:eastAsia"), "Arial Unicode MS")
                    run.font.size = Pt(8.5)
                in_code = False
            i += 1
            continue
        if in_code:
            code_lines.append(line)
            i += 1
            continue
        if not skipped_title_metadata:
            if stripped.startswith("# ") or stripped.startswith("版本日期：") or stripped.startswith("适用对象：") or stripped.startswith("依据范围：") or not stripped:
                i += 1
                continue
            skipped_title_metadata = True
        if stripped.startswith("|") and i + 1 < len(lines) and lines[i + 1].strip().startswith("|"):
            rows, i = parse_table(lines, i)
            add_table(doc, rows)
            continue
        heading = re.match(r"^(#{2,4})\s+(.+)$", stripped)
        if heading:
            level = min(len(heading.group(1)) - 1, 3)
            doc.add_paragraph(heading.group(2), style=f"Heading {level}")
        elif re.match(r"^\d+\.\s+", stripped):
            p = doc.add_paragraph(style="List Number")
            add_inline(p, re.sub(r"^\d+\.\s+", "", stripped))
        elif stripped.startswith("- "):
            p = doc.add_paragraph(style="List Bullet")
            add_inline(p, stripped[2:])
        elif stripped:
            p = doc.add_paragraph()
            add_inline(p, stripped)
        i += 1

    settings = doc.settings._element
    update_fields = OxmlElement("w:updateFields")
    update_fields.set(qn("w:val"), "true")
    settings.append(update_fields)
    doc.core_properties.title = "7DG 成绩分析平台项目逻辑说明"
    doc.core_properties.subject = "系统架构 业务流程 数据模型 接口与运维"
    doc.core_properties.author = "7DG"
    doc.save(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    build()
