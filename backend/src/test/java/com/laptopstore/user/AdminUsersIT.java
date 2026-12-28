package com.laptopstore.user;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminUsersIT extends AdminHttpTestSupport {
    @Test
    void defaultListReturnsActiveOnlyAndSortsTiesByIdAcrossPages() throws Exception {
        // Isolate the default list from the other tests sharing the Spring context.
        var prefix = "Tìm%_" + customerId + "!";
        db.update("update users set full_name = ? where id = ?", "TìmXX" + customerId + "!", id(registerOtherUser()));
        db.update("update users set full_name = ? where id in (?, ?)", prefix, customerId, adminId);
        long inactive = id(registerOtherUser());
        db.update("update users set full_name = ?, deleted_at = now() where id = ?", prefix, inactive);
        var term = "  " + prefix.toUpperCase(java.util.Locale.ROOT) + "  ";
        asAdmin(get(USERS).param("q", term))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20)).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1)).andExpect(jsonPath("$.items[0].id").value(adminId))
                .andExpect(jsonPath("$.items[0].deletedAt").value(nullValue()))
                .andExpect(jsonPath("$.items[0].passwordHash").doesNotHaveJsonPath());
        asAdmin(get(USERS).param("q", term).param("status", "ALL").param("page", "1").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1)).andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.items[0].id").value(adminId));
        asAdmin(get(USERS).param("q", term).param("status", "DELETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(inactive));
        asAdmin(get(USERS + "/" + inactive)).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").isString()).andExpect(jsonPath("$.fullName").value(prefix))
                .andExpect(jsonPath("$.role").value("CUSTOMER")).andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.passwordHash").doesNotHaveJsonPath());
        asAdmin(get(USERS).param("q", email.toUpperCase(java.util.Locale.ROOT)).param("status", "ACTIVE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(customerId));
        for (String sort : List.of("fullName,asc", "email,desc", "createdAt,asc", "id,asc")) {
            asAdmin(get(USERS).param("q", term).param("sort", sort).param("size", "100"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
        }
    }

    @Test
    void rejectsUnapprovedFiltersSortAndPageValues() throws Exception {
        for (String query : List.of("sort=role,desc", "sort=createdAt,sideways", "sort=id,asc,email",
                "sort=id,asc&sort=email,desc", "sort=", "size=", "page=", "size=101", "size=0", "size=x", "page=-1",
                "page=2147483647", "page=1.2", "page=1&page=2", "status=UNKNOWN", "status=", "role=ADMIN")) {
            asAdmin(get(USERS + "?" + query)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        asAdmin(get(USERS).param("q", "a\0b")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        for (String badId : List.of("abc", "-1", "9223372036854775808")) {
            asAdmin(get(USERS + "/" + badId)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    void checksCsrfAndRoleIndependentlyForAllFourRoutes() throws Exception {
        String path = USERS + "/" + customerId;
        for (var request : List.of(get(USERS), get(path), withCsrf(delete(path)), withCsrf(post(path + "/restore")))) {
            mvc.perform(request).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mvc.perform(request.header("Authorization", "Bearer " + access(customer)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        for (var write : List.of(delete(path), post(path + "/restore"))) {
            asAdmin(write).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
    }

    @Test
    void missingUsersAndAdminTargetsCannotBeModified() throws Exception {
        long otherAdmin = id(registerOtherUser());
        db.update("update users set role = 'ADMIN' where id = ?", otherAdmin);
        for (long target : List.of(adminId, otherAdmin)) {
            closeAccount(target).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ADMIN_ACTION_FORBIDDEN"));
            restore(target).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ADMIN_ACTION_FORBIDDEN"));
        }
        long missing = Long.MAX_VALUE;
        for (var action : List.of(asAdmin(get(USERS + "/" + missing)), closeAccount(missing), restore(missing))) {
            action.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
        }
    }

    @Test
    void missingReadersFailClosedButDoNotPreventRestorationOrRepeatedRequests() throws Exception {
        closeAccount(customerId).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ACCOUNT_CHECK_UNAVAILABLE"));
        me(customer).andExpect(status().isOk());
        db.update("update users set deleted_at = now() where id = ?", customerId);
        closeAccount(customerId).andExpect(status().isNoContent());
        restore(customerId).andExpect(status().isNoContent());
        restore(customerId).andExpect(status().isNoContent());
        asAdmin(get(USERS + "/" + customerId)).andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").value(nullValue()));
    }
}
