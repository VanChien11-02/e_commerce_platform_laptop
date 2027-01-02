package com.laptopstore.checkout.delivery;

import com.laptopstore.cart.repository.CartRepository;
import com.laptopstore.order.port.DeliverySnapshot.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.core.env.Environment;

/** Merchant policy only: no route response or credentials are included. */
public record DeliveryTariffs(String pickupEtaLabel, Home standard, Home express) {
    public record Home(long baseFee, long includedMeters, long extraPerKm, long maxMeters, String etaLabel) {
        public Home {
            etaLabel = label(etaLabel);
            if (baseFee <= 0 || extraPerKm <= 0 || includedMeters < 0 || maxMeters < includedMeters || maxMeters > 1_000_000)
                throw invalid();
            try {
                long maximum = Math.addExact(baseFee, Math.multiplyExact((maxMeters-includedMeters+999)/1000, extraPerKm));
                if (baseFee > CartRepository.MAX_SAFE_MONEY || extraPerKm > CartRepository.MAX_SAFE_MONEY || maximum > CartRepository.MAX_SAFE_MONEY) throw invalid();
            } catch (ArithmeticException failure) { throw invalid(); }
        }
        public long fee(long meters) { return baseFee + Math.max(0, (meters-includedMeters+999)/1000)*extraPerKm; }
        public boolean acceptsFee(long fee) { return fee >= baseFee && fee <= fee(maxMeters) && (fee-baseFee)%extraPerKm == 0; }
    }
    public DeliveryTariffs { pickupEtaLabel = label(pickupEtaLabel); }
    public Home home(Method method) {
        return switch (method) { case STANDARD -> standard; case EXPRESS -> express; default -> throw new IllegalArgumentException("Home delivery method required"); };
    }
    public static DeliveryTariffs from(Environment env) {
        return new DeliveryTariffs(env.getProperty("app.delivery.tariffs.pickup-eta-label", "Sau khi cửa hàng xác nhận sẵn sàng"),
            read(env,"standard",20000,5000,3000,50000,"1–2 ngày"), read(env,"express",35000,3000,5000,20000,"2–4 giờ"));
    }
    private static Home read(Environment env, String method, long base, long included, long step, long max, String eta) {
        String prefix = "app.delivery.tariffs."+method+".";
        return new Home(env.getProperty(prefix+"base-fee",Long.class,base), env.getProperty(prefix+"included-meters",Long.class,included),
            env.getProperty(prefix+"extra-per-km",Long.class,step), env.getProperty(prefix+"max-meters",Long.class,max), env.getProperty(prefix+"eta-label",eta));
    }
    public String version(String rawVersion, String origin, String provider, String originPlaceId) {
        // Length-prefixed fields avoid ambiguity even when a label contains delimiters/newlines.
        StringBuilder canonical = new StringBuilder();
        for (var field : new String[]{"tariffs-v1",origin,provider,originPlaceId,pickupEtaLabel,
            Long.toString(standard.baseFee),Long.toString(standard.includedMeters),Long.toString(standard.extraPerKm),Long.toString(standard.maxMeters),standard.etaLabel,
            Long.toString(express.baseFee),Long.toString(express.includedMeters),Long.toString(express.extraPerKm),Long.toString(express.maxMeters),express.etaLabel})
            canonical.append(field.length()).append(':').append(field);
        try { return rawVersion+":"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable",impossible); }
    }
    private static String label(String value) {
        String normalized = DeliveryPolicy.normalize(value);
        if (normalized.isBlank() || normalized.length()>120) throw invalid();
        return normalized;
    }
    private static IllegalStateException invalid() { return new IllegalStateException("Cấu hình bảng phí delivery không hợp lệ."); }
}
