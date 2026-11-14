package tr.edu.cu.ems.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tr.edu.cu.ems.config.SecurityConfig;

class SessionSecurityTest {
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, CsrfController.class})
    static class Config {
        @Bean UserDetailsService users(PasswordEncoder encoder) {
            return new org.springframework.security.provisioning.InMemoryUserDetailsManager(
                User.withUsername("demo@ems.local").password(encoder.encode("Test12345!"))
                    .authorities("PROFILE_READ_OWN").build());
        }
    }
    AnnotationConfigWebApplicationContext context;
    MockMvc mvc;
    @BeforeEach void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext()); context.register(Config.class); context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    @AfterEach void close() { context.close(); }

    @Test void apiWithoutLoginReturns401AndNoBrowserBasicChallenge() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized())
            .andExpect(header().doesNotExist("WWW-Authenticate"));
    }
    @Test void pageWithoutLoginRedirectsToLogin() throws Exception {
        mvc.perform(get("/leaves.html")).andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/login.html"));
    }
    @Test void csrfEndpointIsPublicAndCreatesToken() throws Exception {
        mvc.perform(get("/api/csrf")).andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty()).andExpect(jsonPath("$.headerName").value("X-CSRF-TOKEN"));
    }
    @Test void loginWithoutCsrfIsForbidden() throws Exception {
        mvc.perform(post("/login").param("username","demo@ems.local").param("password","Test12345!"))
            .andExpect(status().isForbidden());
    }
    @Test void badPasswordReturns401() throws Exception {
        mvc.perform(post("/login").with(csrf()).param("username","demo@ems.local").param("password","wrong"))
            .andExpect(status().isUnauthorized());
    }
    @Test void loginRotatesSessionAndLogoutInvalidatesIt() throws Exception {
        var anonymous = new MockHttpSession(); String initial = anonymous.getId();
        var result = mvc.perform(post("/login").session(anonymous).with(csrf())
            .param("username","demo@ems.local").param("password","Test12345!"))
            .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session); assertNotEquals(initial, session.getId());
        assertNotNull(session.getAttribute("SPRING_SECURITY_CONTEXT"));
        mvc.perform(post("/api/leave-requests/1/submit").session(session))
            .andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session).with(csrf())).andExpect(status().isOk());
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }
    @Test void basicCredentialsDoNotBypassSessionLogin() throws Exception {
        mvc.perform(get("/api/me").header("Authorization","Basic ZGVtb0BlbXMubG9jYWw6VGVzdDEyMzQ1IQ=="))
            .andExpect(status().isUnauthorized());
    }
}
