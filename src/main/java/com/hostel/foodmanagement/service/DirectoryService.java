package com.hostel.foodmanagement.service;

import com.hostel.foodmanagement.dto.PersonForm;
import com.hostel.foodmanagement.entity.Account;
import com.hostel.foodmanagement.entity.Account.Role;
import com.hostel.foodmanagement.repository.*;
import java.util.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class DirectoryService {
    private final AccountRepository accounts;
    private final DirectoryRepository directory;
    private final PasswordEncoder encoder;

    public DirectoryService(AccountRepository accounts, DirectoryRepository directory, PasswordEncoder encoder) {
        this.accounts=accounts;
        this.directory=directory;
        this.encoder=encoder;
    }

    public Map<String,Object> search(Role role,String q,String hostel,String department,String status,int page) {
        return directory.search(role,q.strip(),hostel,department,status,page);
    }

    public Map<String,Object> person(long id, Role role) { return directory.person(id,role); }
    public List<Map<String,Object>> history(long id, Role role) { return directory.history(id,role); }

    private String hash(String password) {
        if (!AccountService.validPassword(password)) throw new IllegalArgumentException("Use at least 12 characters and at most 72 UTF-8 bytes.");
        return encoder.encode(password);
    }

    @Transactional
    public long save(long actor, Role role, Long id, PersonForm p, String password) {
        if (role == Role.ADMIN) throw new IllegalArgumentException("Invalid account type.");
        boolean create = id == null;
        boolean complete = role == Role.STUDENT
                ? StringUtils.hasText(p.department()) && StringUtils.hasText(p.year()) && StringUtils.hasText(p.hostel()) && StringUtils.hasText(p.room())
                : StringUtils.hasText(p.designation());
        if (!complete) throw new IllegalArgumentException("Complete all required details.");
        if (create) {
            var account = accounts.saveAndFlush(new Account(p.fullName(),p.email(),hash(password),role));
            id = account.getUserId();
        } else {
            directory.person(id,role);
        }
        directory.saveDetails(id,role,p,create);
        directory.audit(actor,create?"ACCOUNT_CREATED":"ACCOUNT_UPDATED","USER",id);
        return id;
    }

    @Transactional
    public void reset(long actor, Role role,long id,String temporary) {
        Account target = accounts.findById(id).orElseThrow(() -> new IllegalArgumentException("Unknown account."));
        if (role == Role.ADMIN || role != target.getRole()) throw new IllegalArgumentException("Invalid account type.");
        String encoded = hash(temporary);
        if (encoder.matches(temporary,target.getPasswordHash())) throw new IllegalArgumentException("Choose a different password.");
        directory.password(id,encoded,true,target.getPasswordHash());
        directory.audit(actor,"PASSWORD_RESET","USER",id);
    }

    @Transactional
    public void change(Account user,String current,String password,String confirm) {
        if (!encoder.matches(current,user.getPasswordHash())) throw new IllegalArgumentException("Current password is incorrect.");
        if (!password.equals(confirm) || password.equals(current)) throw new IllegalArgumentException("Choose a different password and repeat it exactly.");
        directory.password(user.getUserId(),hash(password),false,user.getPasswordHash());
        directory.audit(user.getUserId(),"PASSWORD_CHANGED","USER",user.getUserId());
    }

    @Transactional
    public void phone(long id,String phone) {
        if (!phone.matches("\\+?[0-9]{7,15}")) throw new IllegalArgumentException("Enter 7–15 digits with an optional + prefix.");
        directory.phone(id,phone);
        directory.audit(id,"CONTACT_UPDATED","USER",id);
    }
}
