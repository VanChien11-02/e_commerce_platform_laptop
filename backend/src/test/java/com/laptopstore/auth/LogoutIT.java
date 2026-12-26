package com.laptopstore.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LogoutIT extends SessionHttpTestSupport {
    @Test
    void logoutRevokesOnlyTheCookieSessionAndRotatesCsrfEvenWhenRepeated() throws Exception {
        var first = signIn(true);
        var second = signIn(false);
        var csrf = first.getCookie(CSRF);
        var result = mvc.perform(write(LOGOUT, csrf).cookie(first.getCookie(COOKIE)))
                .andExpect(status().isNoContent()).andExpect(content().string("")).andReturn().getResponse();
        checkCookie(result, 0);
        var rotated = result.getCookie(CSRF);
        assertThat(rotated.getValue().equals(csrf.getValue())).isFalse();
        me(first).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REVOKED"));
        refresh(first).andExpect(status().isUnauthorized());
        mvc.perform(write(LOGOUT, rotated)).andExpect(status().isNoContent());
        mvc.perform(write(LOGOUT, rotated).cookie(first.getCookie(COOKIE))).andExpect(status().isNoContent());
        me(second).andExpect(status().isOk());
        refresh(second).andExpect(status().isOk());
    }

    @Test
    void expiredAccessTokenIsNotNeededForLogout() throws Exception {
        var login = signIn(true);
        when(clock.instant()).thenReturn(START.plusSeconds(900));
        me(login).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
        mvc.perform(write(LOGOUT, login.getCookie(CSRF)).cookie(login.getCookie(COOKIE)))
                .andExpect(status().isNoContent());
        refresh(login).andExpect(status().isUnauthorized());
    }

    @Test
    void missingOrWrongCsrfCannotChangeSession() throws Exception {
        var login = signIn(true);
        for (String path : new String[]{REFRESH, LOGOUT}) {
            var cookies = login.getCookies();
            mvc.perform(post(path).cookie(cookies)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
            mvc.perform(post(path).cookie(cookies).header(HEADER, "wrong")
                            .header("Authorization", "Bearer " + access(login)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
        refresh(login).andExpect(status().isOk());
    }
}
