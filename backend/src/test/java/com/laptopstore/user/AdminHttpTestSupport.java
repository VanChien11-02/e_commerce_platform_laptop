package com.laptopstore.user;

import com.laptopstore.auth.SessionHttpTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

abstract class AdminHttpTestSupport extends SessionHttpTestSupport {
    static final String USERS = "/api/v1/admin/users";
    MockHttpServletResponse customer;
    MockHttpServletResponse admin;
    long customerId;
    long adminId;

    @BeforeEach
    void prepareAccounts() throws Exception {
        customer = signIn(true);
        customerId = id(customer);
        admin = registerOtherUser();
        adminId = id(admin);
        db.update("update users set role = 'ADMIN' where id = ?", adminId);
    }

    long id(MockHttpServletResponse login) throws Exception {
        return body(login).at("/user/id").asLong();
    }

    ResultActions asAdmin(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", "Bearer " + access(admin)));
    }

    MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) {
        var csrf = admin.getCookie(CSRF);
        return request.secure(true).cookie(csrf).header(HEADER, csrf.getValue());
    }

    ResultActions closeAccount(long target) throws Exception {
        return asAdmin(withCsrf(delete(USERS + "/" + target)));
    }

    ResultActions restore(long target) throws Exception {
        return asAdmin(withCsrf(post(USERS + "/" + target + "/restore")));
    }

    ResultActions attemptLogin() throws Exception {
        return mvc.perform(withCsrf(post("/api/v1/auth/login")).contentType("application/json")
                .content(json.writeValueAsBytes(java.util.Map.of("email", email, "password", password))));
    }
}
