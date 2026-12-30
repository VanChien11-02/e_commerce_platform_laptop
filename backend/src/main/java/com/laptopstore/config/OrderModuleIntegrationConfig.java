package com.laptopstore.config;

import com.laptopstore.order.port.OrderRefundPort;
import com.laptopstore.payment.port.OrderRefundHook;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình tích hợp chiều TV3 ({@code order}) → TV4 ({@code payment}).
 * Bean thường ưu tiên thay thế {@code JdbcOrderRefundAdapter} ({@code @Fallback}),
 * bảo đảm mọi cập nhật {@code bank_transactions} đi qua {@link OrderRefundHook} của TV4
 * trong cùng giao dịch của bên gọi.
 */
@Configuration
public class OrderModuleIntegrationConfig {

    @Bean
    OrderRefundPort orderRefundPort(OrderRefundHook hook) {
        return hook::markOrderTransactionsPendingRefund;
    }
}
