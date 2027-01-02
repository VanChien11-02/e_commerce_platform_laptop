package com.laptopstore.payment;

import com.laptopstore.payment.service.VietQrService;
import com.laptopstore.payment.service.VietQrService.VietQrData;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VietQrServiceTest {
    private final VietQrService service = new VietQrService();

    @Test
    void computesStandardCrc16CcittFalseCheckValue() {
        // Official standard test vector for CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF): "123456789" -> 0x29B1
        assertThat(VietQrService.crc16CcittFalse("123456789")).isEqualTo("29B1");
    }

    @Test
    void generatesValidEmvCoNapasPayloadAndQuickLinkUrlWhenVisible() {
        VietQrData data = service.buildForTransfer(
            "970436",
            "1029384756",
            "CONG TY LAPTOP STORE",
            "compact2",
            17_600_000L,
            "LAPTOP42",
            true
        );

        assertThat(data.enabled()).isTrue();
        assertThat(data.bankBin()).isEqualTo("970436");
        assertThat(data.template()).isEqualTo("compact2");
        assertThat(data.imageUrl()).isEqualTo(
            "https://img.vietqr.io/image/970436-1029384756-compact2.png?amount=17600000&addInfo=LAPTOP42&accountName=CONG%20TY%20LAPTOP%20STORE"
        );

        String payload = data.payload();
        assertThat(payload).startsWith("000201010212");
        assertThat(payload).contains("A000000727");
        assertThat(payload).contains("970436");
        assertThat(payload).contains("1029384756");
        assertThat(payload).contains("QRIBFTTA");
        assertThat(payload).contains("5303704");
        assertThat(payload).contains("540817600000");
        assertThat(payload).contains("5802VN");
        assertThat(payload).contains("LAPTOP42");

        // Verify trailing CRC matches recomputed CRC over payload excluding last 4 hex chars
        String withoutCrc = payload.substring(0, payload.length() - 4);
        String actualCrc = payload.substring(payload.length() - 4);
        assertThat(withoutCrc).endsWith("6304");
        assertThat(actualCrc).isEqualTo(VietQrService.crc16CcittFalse(withoutCrc));
    }

    @Test
    void hidesQrImageAndPayloadWhenQrIsNotVisible() {
        VietQrData hidden = service.buildForTransfer(
            "970436",
            "1029384756",
            "CONG TY LAPTOP STORE",
            "compact2",
            17_600_000L,
            "LAPTOP42",
            false
        );

        assertThat(hidden.enabled()).isFalse();
        assertThat(hidden.bankBin()).isEqualTo("970436");
        assertThat(hidden.imageUrl()).isNull();
        assertThat(hidden.payload()).isNull();
    }

    @Test
    void disablesVietQrGracefullyWhenBankBinInvalidOrBlank() {
        VietQrData invalidBin = service.buildForTransfer(
            "INVALID",
            "1029384756",
            "CONG TY LAPTOP STORE",
            "unknown-template",
            17_600_000L,
            "LAPTOP42",
            true
        );

        assertThat(invalidBin.enabled()).isFalse();
        assertThat(invalidBin.bankBin()).isNull();
        assertThat(invalidBin.template()).isEqualTo("compact2");
        assertThat(invalidBin.imageUrl()).isNull();
        assertThat(invalidBin.payload()).isNull();
    }
}
