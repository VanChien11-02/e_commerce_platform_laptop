package com.laptopstore.cart.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

/** Không cho Jackson âm thầm đổi 1.5 hoặc chuỗi thành ID/số lượng khác. */
public final class CartJsonNumbers {
    private CartJsonNumbers() {}
    public static class WholeLong extends JsonDeserializer<Long> {
        @Override public Long deserialize(JsonParser p, DeserializationContext context) throws IOException {
            if (!p.isExpectedNumberIntToken()) return (Long) context.handleUnexpectedToken(Long.class, p);
            var value = p.getBigIntegerValue();
            try { return value.longValueExact(); }
            catch (ArithmeticException failure) { throw context.weirdNumberException(value, Long.class, "ID vượt giới hạn."); }
        }
    }
    public static class WholeInteger extends JsonDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser p, DeserializationContext context) throws IOException {
            if (!p.isExpectedNumberIntToken()) return (Integer) context.handleUnexpectedToken(Integer.class, p);
            var value = p.getBigIntegerValue();
            try { return value.intValueExact(); }
            catch (ArithmeticException failure) { throw context.weirdNumberException(value, Integer.class, "Số lượng vượt giới hạn."); }
        }
    }
}
