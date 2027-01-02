package com.laptopstore.voucher.dto;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

/** Giới hạn coercion trong DTO voucher; không thay quy tắc Jackson của module khác. */
public final class VoucherJsonValues {
    private VoucherJsonValues() {}

    public static class WholeLong extends JsonDeserializer<Long> {
        @Override public Long deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.isExpectedNumberIntToken()) return (Long) context.handleUnexpectedToken(Long.class, parser);
            var value = parser.getBigIntegerValue();
            try { return value.longValueExact(); }
            catch (ArithmeticException failure) { throw context.weirdNumberException(value, Long.class, "Số nguyên vượt giới hạn."); }
        }
    }

    public static class WholeInteger extends JsonDeserializer<Integer> {
        @Override public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.isExpectedNumberIntToken()) return (Integer) context.handleUnexpectedToken(Integer.class, parser);
            var value = parser.getBigIntegerValue();
            try { return value.intValueExact(); }
            catch (ArithmeticException failure) { throw context.weirdNumberException(value, Integer.class, "Số nguyên vượt giới hạn."); }
        }
    }

    public static class BooleanValue extends JsonDeserializer<Boolean> {
        @Override public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.hasToken(JsonToken.VALUE_TRUE) || parser.hasToken(JsonToken.VALUE_FALSE)) return parser.getBooleanValue();
            return (Boolean) context.handleUnexpectedToken(Boolean.class, parser);
        }
    }
}
