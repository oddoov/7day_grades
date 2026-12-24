package top.itfswl.sevendg.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import top.itfswl.sevendg.config.SevenDayProperties;

import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SevenDayWebRulesTest {
    @Test void rulesRequireCanonicalPublicAddressesAndSpecificPorts() {
        for (String invalid : List.of("127.0.0.1:3128", "169.254.169.254:80", "10.1.0.0/24:3128",
                "192.168.0.1:3128", "0.0.0.0/0:80", "8.8.8.1/24:80", "8.8.8.8:65536",
                "8.8.8.8:0", "8.8.8.8/23:443", "hostname:8080", "8.8.8.8:80/path")) {
            assertFalse(SevenDayRoutes.validWebRule(invalid), invalid);
        }
        assertTrue(SevenDayRoutes.validWebRule("8.8.8.8:3128"));
        assertTrue(SevenDayRoutes.validWebRule("8.8.8.0/24:3128"));
    }

    @Test void saveThenChooseUsesNewRevisionAndCannotRemoveActiveRule() throws Exception {
        var db = mock(JdbcTemplate.class);
        var rs = mock(ResultSet.class);
        when(rs.getLong(1)).thenReturn(0L, 1L, 2L);
        when(rs.getString(2)).thenReturn("default", "default", "8.8.8.8:3128");
        when(rs.getString(3)).thenReturn("[]");
        when(rs.getString(4)).thenReturn(null, "8.8.8.0/24:3128");
        when(db.queryForObject(anyString(), any(RowMapper.class))).thenAnswer(invocation ->
                ((RowMapper<?>) invocation.getArgument(1)).mapRow(rs, 0));
        when(db.update(contains("web_rules=?"), eq("8.8.8.0/24:3128"), eq(0L))).thenReturn(1);
        when(db.update(contains("active_route=?"), eq("8.8.8.8:3128"), anyString(), eq(1L))).thenReturn(1);
        var service = new SevenDayRoutes(new SevenDayProperties(), db, new ObjectMapper());
        var rules = service.saveRules(new SevenDayRoutes.RulesUpdate(0, List.of("8.8.8.0/24:3128")));
        assertTrue(rules.hasNetworks());
        assertEquals(1, rules.settings().revision());
        var saved = service.save(new SevenDayRoutes.Settings(rules.settings().revision(), "8.8.8.8:3128",
                List.of(new SevenDayRoutes.Profile("8.8.8.8:3128", "测试"))));
        assertEquals(2, saved.settings().revision());
        assertTrue(saved.approved().contains("8.8.8.8:3128"));
        assertThrows(IllegalArgumentException.class, () -> service.saveRules(new SevenDayRoutes.RulesUpdate(2, List.of())));
    }
}
