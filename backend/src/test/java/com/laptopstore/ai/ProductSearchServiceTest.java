package com.laptopstore.ai;

import com.laptopstore.ai.service.ProductSearchService;
import com.laptopstore.ai.service.ProductSearchService.SearchCriteria;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductSearchServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void usesParameterizedQueryAndNeverInterpolatesUserKeywordsIntoSql() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());

        ProductSearchService service = new ProductSearchService(jdbc);
        String maliciousKeyword = "'; DROP TABLE products; --";

        service.searchCandidates(new SearchCriteria(
            10_000_000L,
            20_000_000L,
            "Dell",
            16,
            512,
            false,
            1600,
            List.of(maliciousKeyword),
            false,
            10
        ));

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> paramsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(sqlCaptor.capture(), any(RowMapper.class), paramsCaptor.capture());

        String sql = sqlCaptor.getValue();
        assertThat(sql).doesNotContain("DROP TABLE");
        assertThat(sql).contains("p.active = true");
        assertThat(sql).contains("v.active = true");
        assertThat(sql).contains("coalesce(s.available_qty, 0) > 0");
        assertThat(sql).contains("LIMIT ?");
        assertThat(paramsCaptor.getValue()).contains("Dell", 10_000_000L, 20_000_000L, 16, 512, 1600, maliciousKeyword, 10);
    }
}
