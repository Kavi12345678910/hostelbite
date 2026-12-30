package com.hostel.foodmanagement.security;

import com.hostel.foodmanagement.entity.Account;
import java.time.LocalDateTime;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

public class PortalUser extends User {
    private final Long id;
    private final String salt;

    public PortalUser(Account account, LocalDateTime now) {
        super(account.getEmail(), account.getPasswordHash(), account.isActive(), true, true,
                !account.isLocked(now), AuthorityUtils.createAuthorityList("ROLE_" + account.getRole()));
        id = account.getUserId();
        // A new BCrypt salt is generated on every password change. Retain no hash in the session.
        salt = account.getPasswordHash().substring(0, 29);
    }

    public boolean matches(Account account) {
        return id.equals(account.getUserId()) && account.isActive() && account.getPasswordHash().startsWith(salt)
                && getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + account.getRole()));
    }
}
