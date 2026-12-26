package com.laptopstore.order;

import com.laptopstore.auth.SessionHttpTestSupport;
import com.laptopstore.config.AccountClosureChecksAdapter;
import com.laptopstore.config.AccountClosureChecksAdapter.OrderReader;
import com.laptopstore.config.AccountClosureChecksAdapter.RefundReader;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.service.OrderAccountClosureQuery;
import com.laptopstore.order.service.OrderCreationService;
import com.laptopstore.order.service.OrderService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(OrderAccountClosureIT.Tv4RefundReaderFixture.class)
class OrderAccountClosureIT extends SessionHttpTestSupport {

    @TestConfiguration(proxyBeanMethods = false)
    static class Tv4RefundReaderFixture {
        @Bean
        RefundReader refundReader(JdbcTemplate db) {
            return userId -> Boolean.TRUE.equals(db.queryForObject("""
                    select exists(
                        select 1
                        from bank_transactions b
                        join orders o on b.order_id = o.id
                        where o.user_id = ? and b.refund_status = 'PENDING'
                    )
                    """, Boolean.class, userId));
        }
    }

    @Autowired
    private AccountClosureChecksAdapter closureAdapter;

    @Autowired
    private OrderReader wiredOrderReader;

    @Autowired
    private OrderCreationService orderCreationService;

    @Autowired
    private OrderService orderService;

    @Test
    void wiresOrderAccountClosureQueryAndBlocksUntilOrdersAndRefundsClear() throws Exception {
        assertThat(wiredOrderReader).isInstanceOf(OrderAccountClosureQuery.class);
        assertThat(closureAdapter.orders()).contains(wiredOrderReader);

        MockHttpServletResponse customer = signIn(true);
        long customerId = body(customer).at("/user/id").asLong();
        MockHttpServletResponse admin = registerOtherUser();
        long adminId = body(admin).at("/user/id").asLong();
        db.update("update users set role = 'ADMIN' where id = ?", adminId);

        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        Long brandId = db.queryForObject("insert into brands(name) values (?) returning id", Long.class, "ClosureBrand-" + tag);
        Long productId = db.queryForObject("insert into products(brand_id, name, slug) values (?, ?, ?) returning id",
            Long.class, brandId, "ClosureLaptop " + tag, "closure-" + tag.toLowerCase());
        Long cpuId = db.queryForObject("insert into cpus(brand, series, model) values ('Intel', 'Core i5', ?) returning id",
            Long.class, "ClosureCPU-" + tag);
        Long gpuId = db.queryForObject("insert into gpus(brand, model, type) values ('Intel', ?, 'INTEGRATED') returning id",
            Long.class, "ClosureGPU-" + tag);
        String sku = "CL_" + tag;
        Long variantId = db.queryForObject("""
                insert into product_variants(product_id, sku, cpu_id, ram_gb, ssd_gb, gpu_id, color, list_price, warranty_months)
                values (?, ?, ?, 16, 512, ?, 'Bạc', 16900000, 12) returning id
                """, Long.class, productId, sku, cpuId, gpuId);
        Long supplierId = db.queryForObject("insert into suppliers(code, name) values (?, ?) returning id",
            Long.class, "CLSUP" + tag, "Closure Supplier " + tag);
        db.update("""
                insert into stock_movements(variant_id, kind, delta, supplier_id, reference_code, unit_cost, actor_id)
                values (?, 'IMPORT', 2, ?, ?, 15000000, ?)
                """, variantId, supplierId, "CLPN" + tag, adminId);

        OrderActor adminActor = new OrderActor(adminId, "admin@closure.test", "Admin", "ADMIN");
        OrderResponse order = orderCreationService.createOrder(new CreateOrderCommand(
            customerId,
            UUID.randomUUID(),
            null,
            "An",
            "012345678",
            "Hà Nội",
            PaymentMethod.COD,
            null,
            null,
            0L,
            0L,
            null,
            Instant.parse("2026-12-25T03:00:00Z"),
            null,
            null,
            List.of(new CreateOrderCommand.ItemSnapshot(variantId, "ClosureLaptop", sku, "i5 / 16 / 512", 12, 16_900_000L, 1))
        ));

        // 1. PENDING -> 409 USER_HAS_PENDING_ORDERS
        closeAccount(admin, customerId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));

        // 2. CONFIRMED -> 409 USER_HAS_PENDING_ORDERS
        orderService.confirmCodOrder(order.id(), adminActor);
        closeAccount(admin, customerId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));

        // 3. SHIPPING -> 409 USER_HAS_PENDING_ORDERS
        orderService.shipOrder(order.id(), adminActor, "VN-CLOSE");
        closeAccount(admin, customerId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));

        // 4. RETURNING -> 409 USER_HAS_PENDING_ORDERS
        orderService.markOrderReturning(order.id(), adminActor, "Khách từ chối nhận");
        closeAccount(admin, customerId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("USER_HAS_PENDING_ORDERS"));

        // 5. Hoàn tất nhận lại hàng (RETURNED) -> hết đơn xử lý, không còn khoản chờ hoàn -> 204
        orderService.completeOrderReturn(order.id(), adminActor, List.of(
            new com.laptopstore.order.dto.CompleteReturnLineRequest(variantId, 1, 0, null)
        ));
        closeAccount(admin, customerId).andExpect(status().isNoContent());
    }

    private ResultActions closeAccount(MockHttpServletResponse admin, long targetId) throws Exception {
        var csrf = admin.getCookie(CSRF);
        return mvc.perform(delete("/api/v1/admin/users/" + targetId)
            .secure(true)
            .cookie(csrf)
            .header(HEADER, csrf.getValue())
            .header("Authorization", "Bearer " + access(admin)));
    }
}
