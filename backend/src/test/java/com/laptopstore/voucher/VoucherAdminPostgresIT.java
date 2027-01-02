package com.laptopstore.voucher;

import com.fasterxml.jackson.databind.JsonNode;
import com.laptopstore.auth.SessionHttpTestSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class VoucherAdminPostgresIT extends SessionHttpTestSupport {
    private static final String PATH = "/api/v1/admin/vouchers";
    private MockHttpServletResponse admin;
    private MockHttpServletResponse customer;

    @BeforeEach
    void accounts() throws Exception {
        admin = registerOtherUser();
        db.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", body(admin).at("/user/id").asLong());
        customer = signIn(true);
    }

    private Map<String, Object> valid() {
        var data = new LinkedHashMap<String, Object>();
        data.put("code", "VC_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        data.put("discountType", "FIXED"); data.put("discountValue", 300000);
        data.put("maxDiscount", null); data.put("minOrderSubtotal", 15000000);
        data.put("usageLimit", 50); data.put("usageLimitPerUser", 2);
        data.put("startsAt", "2026-01-01T00:00:00+07:00");
        data.put("endsAt", "2028-01-01T00:00:00+07:00"); data.put("active", true);
        return data;
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, MockHttpServletResponse actor)
            throws Exception {
        var csrf = actor.getCookie(CSRF);
        return request.secure(true).cookie(csrf).header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(actor));
    }

    private JsonNode create(Map<String, Object> data) throws Exception {
        return body(mvc.perform(as(post(PATH), admin).contentType("application/json")
            .content(json.writeValueAsBytes(data))).andExpect(status().isCreated()).andReturn().getResponse());
    }

    @Test
    void persistsCreatesEditsAndRepeatedActiveWithoutLosingFields() throws Exception {
        var data = valid(); data.put("code", "  " + data.get("code").toString().toLowerCase() + "  ");
        var created = create(data); long id = created.path("id").asLong();
        assertThat(created.path("code").asText()).isEqualTo(data.get("code").toString().trim().toUpperCase());
        assertThat(created.path("usageCount").asLong()).isZero();
        data.put("code", created.path("code").asText()); data.put("discountType", "PERCENTAGE");
        data.put("discountValue", 10); data.put("maxDiscount", 500000);
        mvc.perform(as(put(PATH + "/" + id), admin).contentType("application/json").content(json.writeValueAsBytes(data)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.discountValue").value(10));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(as(patch(PATH + "/" + id + "/active"), admin).contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.maxDiscount").value(500000));
        }
        var rows = body(mvc.perform(as(get(PATH), admin)).andExpect(status().isOk()).andReturn().getResponse());
        assertThat(rows.findValuesAsText("code")).contains(created.path("code").asText());
        assertThat(db.queryForObject("SELECT active FROM vouchers WHERE id = ?", Boolean.class, id)).isFalse();
        assertThat(db.queryForObject("SELECT discount_value FROM vouchers WHERE id = ?", Long.class, id)).isEqualTo(10L);
    }

    @Test
    void duplicateNormalizedCodeReturns409AndUpdateRollsBack() throws Exception {
        var first = create(valid()); var secondData = valid(); var second = create(secondData);
        secondData.put("code", " " + first.path("code").asText().toLowerCase() + " ");
        mvc.perform(as(post(PATH), admin).contentType("application/json").content(json.writeValueAsBytes(secondData)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VOUCHER_CODE_EXISTS"))
            .andExpect(jsonPath("$.fieldErrors.code").isNotEmpty());
        mvc.perform(as(put(PATH + "/" + second.path("id").asLong()), admin).contentType("application/json")
                .content(json.writeValueAsBytes(secondData)))
            .andExpect(status().isConflict());
        assertThat(db.queryForObject("SELECT code FROM vouchers WHERE id = ?", String.class, second.path("id").asLong()))
            .isEqualTo(second.path("code").asText());
    }

    @Test
    void concurrentCreatesWithSameCodeHaveOneWinner() throws Exception {
        var data = valid();
        byte[] request = json.writeValueAsBytes(data);
        var gate = new java.util.concurrent.CountDownLatch(1);
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> attempt = () -> {
                gate.await(5, java.util.concurrent.TimeUnit.SECONDS);
                return mvc.perform(as(post(PATH), admin).contentType("application/json").content(request))
                    .andReturn().getResponse().getStatus();
            };
            var one = workers.submit(attempt); var two = workers.submit(attempt); gate.countDown();
            assertThat(java.util.List.of(one.get(10, java.util.concurrent.TimeUnit.SECONDS),
                two.get(10, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(db.queryForObject("SELECT count(*) FROM vouchers WHERE code = ?", Long.class,
            data.get("code").toString().toUpperCase(java.util.Locale.ROOT))).isEqualTo(1);
    }

    @Test
    void rejectsInvalidRulesAndUnknownFieldsWithoutInsertingRows() throws Exception {
        var originalCount = db.queryForObject("SELECT count(*) FROM vouchers", Long.class);
        for (var field : Map.<String, Object>of("code", "INVALID SPACE", "discountValue", 0,
                "minOrderSubtotal", -1, "usageLimit", 0, "usageLimitPerUser", -1,
                "endsAt", "2025-01-01T00:00:00Z", "title", "unmapped", "maxDiscount", 1).entrySet()) {
            var data = valid(); data.put(field.getKey(), field.getValue());
            mvc.perform(as(post(PATH), admin).contentType("application/json").content(json.writeValueAsBytes(data)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        var percentage = valid(); percentage.put("discountType", "PERCENTAGE"); percentage.put("discountValue", 101);
        mvc.perform(as(post(PATH), admin).contentType("application/json").content(json.writeValueAsBytes(percentage)))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.discountValue").isNotEmpty());
        var fractional = valid(); fractional.put("discountValue", 1.5);
        mvc.perform(as(post(PATH), admin).contentType("application/json").content(json.writeValueAsBytes(fractional)))
            .andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT count(*) FROM vouchers", Long.class)).isEqualTo(originalCount);
    }

    @Test
    void rejectsNullCoercedAndUnsafeValues() throws Exception {
        for (String invalid : new String[]{"null", "1.5", "9007199254740992", "\"300000\""}) {
            var data = valid();
            String request = json.writeValueAsString(data).replace("\"discountValue\":300000", "\"discountValue\":" + invalid);
            mvc.perform(as(post(PATH), admin).contentType("application/json").content(request))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        for (String invalid : new String[]{"1.5", "2147483648", "\"50\""}) {
            String request = json.writeValueAsString(valid()).replace("\"usageLimit\":50", "\"usageLimit\":" + invalid);
            mvc.perform(as(post(PATH), admin).contentType("application/json").content(request)).andExpect(status().isBadRequest());
        }
        mvc.perform(as(patch(PATH + "/1/active"), admin).contentType("application/json").content("{\"active\":1}"))
            .andExpect(status().isBadRequest());
        mvc.perform(as(post(PATH), admin).contentType("application/json").content("{bad"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_JSON"));
    }

    @Test
    void usageCountExcludesCancelledReturnedAndExpiredQrAndEditsPreserveOrderSnapshot() throws Exception {
        var voucher = create(valid()); long id = voucher.path("id").asLong();
        long buyer = body(customer).at("/user/id").asLong();
        for (String state : new String[]{"PENDING", "CONFIRMED", "CANCELLED", "RETURNED"}) {
            db.update("""
                INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address,
                    status, payment_method, voucher_id, voucher_code, subtotal, discount, cancel_reason)
                VALUES (?, ?, ?, 'A', '0901234567', 'Test', ?, 'COD', ?, ?, 15000000, 300000, ?)
                """, "TEST" + UUID.randomUUID(), buyer, UUID.randomUUID(), state, id,
                voucher.path("code").asText(), "CANCELLED".equals(state) ? "Test hủy" : null);
        }
        db.update("""
            INSERT INTO orders(order_code, user_id, request_key, recipient, phone, shipping_address, payment_method,
                voucher_id, voucher_code, subtotal, discount, created_at, pay_by, hold_until, transfer_code)
            VALUES (?, ?, ?, 'A', '0901234567', 'Test', 'QR', ?, ?, 15000000, 300000,
                '2026-01-01T01:00:00Z', '2026-01-01T01:15:00Z', '2026-01-01T01:30:00Z', ?)
            """, "TEST" + UUID.randomUUID(), buyer, UUID.randomUUID(), id, voucher.path("code").asText(),
            "LT" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase());
        var rows = body(mvc.perform(as(get(PATH), admin)).andExpect(status().isOk()).andReturn().getResponse());
        JsonNode row = null;
        for (JsonNode item : rows) if (item.path("id").asLong() == id) row = item;
        assertThat(row).isNotNull(); assertThat(row.path("usageCount").asLong()).isEqualTo(2);
        var data = valid(); data.put("discountValue", 500000);
        mvc.perform(as(put(PATH + "/" + id), admin).contentType("application/json").content(json.writeValueAsBytes(data)))
            .andExpect(status().isOk());
        assertThat(db.queryForList("SELECT DISTINCT discount FROM orders WHERE voucher_id = ?", Long.class, id))
            .containsExactly(300000L);
        assertThat(db.queryForList("SELECT DISTINCT voucher_code FROM orders WHERE voucher_id = ?", String.class, id))
            .containsExactly(voucher.path("code").asText());
    }

    @Test
    void requiresAdminAndCsrfAndReportsMissingVoucher() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        for (var request : new MockHttpServletRequestBuilder[]{get(PATH), post(PATH), put(PATH + "/1"), patch(PATH + "/1/active")}) {
            mvc.perform(as(request, customer).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        mvc.perform(post(PATH).header("Authorization", "Bearer " + access(admin))
            .contentType("application/json").content(json.writeValueAsBytes(valid())))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(as(put(PATH + "/9223372036854775807"), admin).contentType("application/json").content(json.writeValueAsBytes(valid())))
            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("VOUCHER_NOT_FOUND"));
        mvc.perform(as(patch(PATH + "/9223372036854775807/active"), admin).contentType("application/json").content("{\"active\":true}"))
            .andExpect(status().isNotFound());
        mvc.perform(as(patch(PATH + "/1/active"), admin).contentType("application/json").content("{}"))
            .andExpect(status().isBadRequest());
    }
}
