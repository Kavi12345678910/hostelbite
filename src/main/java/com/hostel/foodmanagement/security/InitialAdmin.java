package com.hostel.foodmanagement.security;

import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.repository.AccountRepository;
import com.hostel.foodmanagement.service.AccountService;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("!test")
public class InitialAdmin implements ApplicationRunner {
    private record Address(@NotBlank @Email @Size(max=254) String email) {}
    private final Environment env;
    private final AccountRepository accounts;
    private final AccountService service;
    private final PasswordEncoder encoder;
    private final Validator validator;

    public InitialAdmin(Environment env, AccountRepository accounts, AccountService service,
                        PasswordEncoder encoder, Validator validator) {
        this.env = env;
        this.accounts = accounts;
        this.service = service;
        this.encoder = encoder;
        this.validator = validator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = env.getProperty("HOSTEL_ADMIN_EMAIL", "").trim();
        String password = env.getProperty("HOSTEL_ADMIN_PASSWORD");
        if ((email.isEmpty() && (password == null || password.isEmpty())) || accounts.existsByRole(Account.Role.ADMIN)) return;
        if (!validator.validate(new Address(email)).isEmpty() || !AccountService.validPassword(password)) {
            throw new IllegalStateException("Provide a valid admin email and password (12+ characters, up to 72 bytes).");
        }
        Account admin = accounts.save(new Account("Hostel Admin", email, encoder.encode(password), Account.Role.ADMIN));
        service.audit(admin, "ADMIN_CREATED");
    }
}
