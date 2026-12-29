package com.hostel.foodmanagement.repository;

import com.hostel.foodmanagement.entity.Account;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Optional<Account> findByEmail(String email);
    boolean existsByRole(Account.Role role);
}
