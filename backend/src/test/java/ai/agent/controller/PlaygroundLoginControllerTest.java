package ai.agent.controller;

import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import ai.agent.security.PlaygroundKeyFiles;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlaygroundLoginControllerTest {

    static final String KEY = "playground-key-0123456789abcdef";
    static final String AUTH = "Bearer " + KEY;

    abstract static class Base {
        @DynamicPropertySource
        static void playgroundKey(DynamicPropertyRegistry registry) {
            registry.add("agent.playground-key-file", () -> PlaygroundKeyFiles.write(KEY));
        }

        @Autowired
        WebApplicationContext context;
        @Autowired
        @Qualifier("springSecurityFilterChain")
        Filter securityFilterChain;
        MockMvc mvc;

        @BeforeEach
        void setUp() {
            mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(securityFilterChain).build();
        }
    }

    @Nested
    @SpringBootTest(properties = { "agent.playground.user=admin", "agent.playground.password=s3cret-pass"})
    class On extends Base {

        @Test
        void signsInAndKeepsTheSession() throws Exception {
            mvc.perform(get("/playground/session").header(HttpHeaders.AUTHORIZATION, AUTH))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("login_required"));

            MvcResult res = mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                            .header("X-Forwarded-Proto", "https")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"s3cret-pass\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user").value("admin"))
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(containsString("agent_session="),
                            containsString("HttpOnly"), containsString("Secure"), containsString("SameSite=Strict"),
                            containsString("Path=/"))))
                    .andReturn();
            Cookie session = res.getResponse().getCookie("agent_session");
            assertThat(session).isNotNull();

            mvc.perform(get("/playground/session").header(HttpHeaders.AUTHORIZATION, AUTH).cookie(session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.login_required").value(true))
                    .andExpect(jsonPath("$.user").value("admin"));
            mvc.perform(get("/playground/session").header(HttpHeaders.AUTHORIZATION, AUTH)
                            .cookie(new Cookie("agent_session", "9999999999.forged")))
                    .andExpect(status().isUnauthorized());

            mvc.perform(post("/playground/logout").header(HttpHeaders.AUTHORIZATION, AUTH))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
        }

        @Test
        void overHttpTheCookieIsNotSecure() throws Exception {
            mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"s3cret-pass\"}"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, not(containsString("Secure"))));
        }

        @Test
        void wrongPasswordIs401AndTooManyAre429() throws Exception {
            for (int i = 0; i < 10; i++) {
                mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                                .header("X-Forwarded-For", "203.0.113.7, 10.0.0.2")
                                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"nope\"}"))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.error.code").value("invalid_credentials"));
            }
            mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                            .header("X-Forwarded-For", "203.0.113.7, 10.0.0.2")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"s3cret-pass\"}"))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.error.code").value("too_many_attempts"));
            // another client is not locked; a forged first entry does not change who it is
            mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                            .header("X-Forwarded-For", "198.51.100.1, 203.0.113.8")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"s3cret-pass\"}"))
                    .andExpect(status().isOk());
        }

        @Test
        void aClientOnAPrivateNetworkCannotDodgeTheLimitByForgingAddresses() throws Exception {
            for (int i = 0; i < 10; i++) {
                mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                                .header("X-Forwarded-For", "198.51.100." + i + ", 10.9.9.66")
                                .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"nope\"}"))
                        .andExpect(status().isUnauthorized());
            }
            mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH)
                            .header("X-Forwarded-For", "198.51.100.99, 10.9.9.66")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"admin\",\"password\":\"s3cret-pass\"}"))
                    .andExpect(status().isTooManyRequests());
        }

        @Test
        void needsTheApiKeyLikeAnyRoute() throws Exception {
            mvc.perform(post("/playground/login").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"admin\",\"password\":\"s3cret-pass\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @SpringBootTest(properties = { "agent.playground.user=", "agent.playground.password="})
    class Off extends Base {

        @Test
        void openWithoutCredentials() throws Exception {
            mvc.perform(get("/playground/session").header(HttpHeaders.AUTHORIZATION, AUTH))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.login_required").value(false));
        }

        @Test
        void refusesWhenTheFrontAsksForALogin() throws Exception {
            mvc.perform(get("/playground/session").header(HttpHeaders.AUTHORIZATION, AUTH).header("X-Login-Required", "1"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("login_not_configured"));
            mvc.perform(post("/playground/login").header(HttpHeaders.AUTHORIZATION, AUTH).header("X-Login-Required", "1")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"a\",\"password\":\"b\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error.code").value("login_not_configured"));
        }
    }
}
