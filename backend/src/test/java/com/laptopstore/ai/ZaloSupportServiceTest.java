package com.laptopstore.ai;

import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.dto.AiChatDtos.AiChatConfigResponse.ZaloPublicConfig;
import com.laptopstore.ai.dto.ZaloHandoffDto;
import com.laptopstore.ai.service.ZaloSupportService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ZaloSupportServiceTest {

    @Test
    void acceptsOfficialZaloUrl() {
        AiProperties props = new AiProperties();
        props.getZalo().setSupportUrl("https://zalo.me/0909123456");
        props.getZalo().setSupportPhone("0909 123 456");

        ZaloSupportService service = new ZaloSupportService(props);
        ZaloPublicConfig cfg = service.getPublicConfig();

        assertThat(cfg.available()).isTrue();
        assertThat(cfg.url()).isEqualTo("https://zalo.me/0909123456");
        assertThat(cfg.phone()).isEqualTo("0909 123 456");
    }

    @Test
    void buildsZaloUrlFromConfiguredPhoneWhenUrlBlank() {
        AiProperties props = new AiProperties();
        props.getZalo().setSupportPhone("+84 912 345 678");

        ZaloSupportService service = new ZaloSupportService(props);
        assertThat(service.resolveValidZaloUrl()).isEqualTo("https://zalo.me/0912345678");
    }

    @Test
    void rejectsNonZaloOrInvalidUrl() {
        AiProperties props = new AiProperties();
        props.getZalo().setSupportUrl("https://evil.example.com/phish");

        ZaloSupportService service = new ZaloSupportService(props);
        assertThat(service.resolveValidZaloUrl()).isNull();
        assertThat(service.getPublicConfig().available()).isFalse();
    }

    @Test
    void triggersHandoffForNegotiationBulkWarrantyStoreStockAndHumanRequest() {
        AiProperties props = new AiProperties();
        props.getZalo().setSupportUrl("https://zalo.me/0909123456");
        ZaloSupportService service = new ZaloSupportService(props);

        ZaloHandoffDto human = service.evaluate("Cho mình gặp nhân viên tư vấn thật", false, false, false);
        assertThat(human.recommended()).isTrue();
        assertThat(human.reason()).isEqualTo("CUSTOMER_REQUESTED_HUMAN");

        ZaloHandoffDto negotiate = service.evaluate("Máy này có thương lượng giảm thêm giá không?", false, false, false);
        assertThat(negotiate.recommended()).isTrue();
        assertThat(negotiate.reason()).isEqualTo("PRICE_NEGOTIATION");

        ZaloHandoffDto bulk = service.evaluate("Công ty mình cần mua số lượng lớn 10 máy", false, false, false);
        assertThat(bulk.recommended()).isTrue();
        assertThat(bulk.reason()).isEqualTo("BULK_ORDER");

        ZaloHandoffDto warranty = service.evaluate("Mình muốn hỏi về bảo hành và đổi trả máy bị lỗi", false, false, false);
        assertThat(warranty.recommended()).isTrue();
        assertThat(warranty.reason()).isEqualTo("WARRANTY_OR_COMPLAINT");

        ZaloHandoffDto storeStock = service.evaluate("Cho hỏi còn hàng tại cửa hàng không để mình qua xem trực tiếp?", false, false, false);
        assertThat(storeStock.recommended()).isTrue();
        assertThat(storeStock.reason()).isEqualTo("STORE_STOCK_CHECK");

        ZaloHandoffDto outOfStock = service.evaluate("Tìm laptop lập trình", false, true, false);
        assertThat(outOfStock.recommended()).isTrue();
        assertThat(outOfStock.reason()).isEqualTo("OUT_OF_STOCK");
    }
}
