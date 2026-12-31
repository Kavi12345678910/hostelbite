package com.hostel.foodmanagement;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.AccountRepository;
import com.hostel.foodmanagement.security.InitialAdmin;
import com.hostel.foodmanagement.service.AccountService;
import jakarta.validation.Validator;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthenticationTest {
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired AccountService service;
    @Autowired Validator validator;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate db;
    private final String password = UUID.randomUUID().toString();
    private final String email = UUID.randomUUID() + "@example.test";

    @BeforeEach
    void checkDatabase() {
        assertThat(db.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("hostel_food_management_test");
    }

    private void register(Account.Role role) {
        accounts.saveAndFlush(new Account("Phase Two", email, encoder.encode(password), role));
    }

    private MockHttpSession signIn(String target) throws Exception {
        var result = mvc.perform(post("/login").with(csrf()).param("username",email).param("password",password))
                .andExpect(redirectedUrl(target)).andReturn();
        return (MockHttpSession)result.getRequest().getSession(false);
    }

    @ParameterizedTest
    @EnumSource(Account.Role.class)
    void roleIsolationAndLogout(Account.Role role) throws Exception {
        register(role);
        String path = "/" + role.name().toLowerCase() + "/dashboard";
        var session = signIn(path);
        mvc.perform(get(path).session(session)).andExpect(status().isOk());
        for (var other : Account.Role.values()) {
            if (role != other) {
                String base = "/" + other.name().toLowerCase();
                mvc.perform(get(base+"/dashboard").session(session)).andExpect(status().isForbidden());
                mvc.perform(get("/api"+base+"/private").session(session)).andExpect(status().isForbidden());
            }
        }
        mvc.perform(post("/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/logout").session(session).with(csrf())).andExpect(redirectedUrl("/login?logout"));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void requiresSessionAndCsrf() throws Exception {
        mvc.perform(get("/admin/dashboard")).andExpect(redirectedUrlPattern("**/login"));
        mvc.perform(post("/login").param("username",email).param("password",password)).andExpect(status().isForbidden());
    }

    @Test
    void staleLoginFormRequiresFreshSignIn() throws Exception {
        register(Account.Role.STUDENT);
        mvc.perform(post("/login").param("_csrf","obsolete-token").param("username",email).param("password",password))
                .andExpect(redirectedUrl("/login?expired"))
                .andExpect(org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated());
        mvc.perform(get("/login?expired")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("This sign-in form expired.")));
        signIn("/student/dashboard");
    }

    @Test
    void wrongPasswordsCauseTemporaryLock() throws Exception {
        register(Account.Role.STAFF);
        for (int i=0; i<5; i++) {
            mvc.perform(post("/login").with(csrf()).param("username", email).param("password","wrong"))
                    .andExpect(redirectedUrl("/login?error"));
        }
        assertThat(db.queryForObject("SELECT locked_until > NOW() FROM users WHERE email=?", Boolean.class,email)).isTrue();
        entityManager.clear();
        signIn("/login?error");
        db.update("UPDATE users SET locked_until=NOW()-INTERVAL 1 MINUTE WHERE email=?", email);
        entityManager.clear();
        signIn("/staff/dashboard");
    }

    @Autowired jakarta.persistence.EntityManager entityManager;

    @Test
    void deactivationRevokesSessionAndRejectsLogin() throws Exception {
        register(Account.Role.STUDENT);
        var session = signIn("/student/dashboard");
        db.update("UPDATE users SET account_status='INACTIVE' WHERE email=?",email);
        entityManager.clear();
        mvc.perform(get("/student/dashboard").session(session)).andExpect(redirectedUrl("/login?error"));
        assertThat(session.isInvalid()).isTrue();
        signIn("/login?error");
    }

    @Test
    void rememberCookieRestoresOnlyItsOwner() throws Exception {
        register(Account.Role.STUDENT);
        var result = mvc.perform(post("/login").with(csrf()).param("username",email).param("password",password)
                .param("remember-me","on")).andExpect(cookie().httpOnly("remember-me",true)).andReturn();
        var cookie = result.getResponse().getCookie("remember-me");
        mvc.perform(get("/student/dashboard").cookie(cookie)).andExpect(status().isOk());
        // Spring Security challenges remember-me users for full login on access denial.
        mvc.perform(get("/admin/dashboard").cookie(cookie)).andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void bootstrapHashesPasswordAndDoesNotReplaceAdmin() {
        var env = new MockEnvironment().withProperty("HOSTEL_ADMIN_EMAIL",email)
                .withProperty("HOSTEL_ADMIN_PASSWORD",password);
        var bootstrap = new InitialAdmin(env, accounts, service, encoder, validator);
        bootstrap.run(null);
        env.setProperty("HOSTEL_ADMIN_PASSWORD",UUID.randomUUID().toString());
        bootstrap.run(null);
        Account user = accounts.findByEmail(email).orElseThrow();
        assertThat(user.getRole()).isEqualTo(Account.Role.ADMIN);
        assertThat(encoder.matches(password,user.getPasswordHash())).isTrue();
    }
}
