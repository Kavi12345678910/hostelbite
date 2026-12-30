package com.hostel.foodmanagement.service;

import com.github.benmanes.caffeine.cache.*;
import com.hostel.foodmanagement.repository.CollectionRepository;
import com.hostel.foodmanagement.repository.CollectionRepository.Window;
import com.hostel.foodmanagement.repository.DirectoryRepository;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CollectionService {
    private final CollectionRepository repo;
    private final DirectoryRepository audit;
    private final Clock clock;
    private final SecureRandom random=new SecureRandom();
    private record Pass(long session,long student,LocalDateTime until) {}
    private final Cache<String,Pass> passes=Caffeine.newBuilder().maximumSize(10000)
            .expireAfterWrite(Duration.ofMinutes(1)).build();

    public CollectionService(CollectionRepository repo,DirectoryRepository audit,Clock clock) {
        this.repo=repo;
        this.audit=audit;
        this.clock=clock;
    }

    private LocalDateTime now() { return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS); }

    @Transactional(readOnly=true)
    public Map<String,Object> page(Long studentUser,Long requested) {
        var time=now();
        var meals=repo.today(time.toLocalDate());
        var model=new HashMap<String,Object>();
        model.put("windows",meals);
        model.put("day",time.toLocalDate());
        var current=meals.stream().filter(w->requested==null?time.isBefore(w.end()):requested==w.id())
                .findFirst().orElse(null);
        if (current!=null) {
            model.put("meal",current);
            model.put("open",!time.isBefore(current.start()) && time.isBefore(current.end()));
            model.put("pending",repo.pending(current.id(),studentUser));
            if (studentUser==null) model.put("recent",repo.recent(current.id()));
        }
        return model;
    }

    private LocalDateTime check(Window window) {
        var time=now();
        if (time.isBefore(window.start()) || !time.isBefore(window.end()))
            throw new IllegalArgumentException("Outside the collection window. Check the meal and time.");
        return time;
    }

    private static byte[] hash(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    public record Code(String value,long id,long seconds) {}

    @Transactional
    public Code issue(long user,long session,boolean counter) {
        var window=repo.lock(session);
        long owner=counter?repo.staff(user):repo.eligible(session,user,null).id();
        var time=check(window);
        var end=time.plusSeconds(60).isBefore(window.end())?time.plusSeconds(60):window.end();
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String token=(counter?"HB-C-":"HB-P-")+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long id=0;
        if (counter) {
            repo.revoke(session,null,time);
            id=repo.record(session,owner,hash(token),time,end,false);
            audit.audit(user,"COUNTER_QR_CREATED","QR",id);
        } else {
            passes.put(HexFormat.of().formatHex(hash(token)),new Pass(session,owner,end));
            audit.audit(user,"MEAL_PASS_CREATED","MEAL_SESSION",session);
        }
        return new Code(token,id,Duration.between(time,end).toSeconds());
    }

    @Transactional
    public void revoke(long user,long session,long id) {
        repo.lock(session);
        repo.staff(user);
        if (repo.revoke(session,id,now())==1) audit.audit(user,"COUNTER_QR_REVOKED","QR",id);
    }

    @Transactional
    public String scan(long user,long session,String token,boolean staff) {
        if (token==null || !token.matches((staff?"HB-P-":"HB-C-")+"[A-Za-z0-9_-]{43}"))
            throw new IllegalArgumentException(staff?"Scan a HostelBite student pass.":"Scan a HostelBite counter code.");
        var window=repo.lock(session);
        var pass=staff?passes.getIfPresent(HexFormat.of().formatHex(hash(token))):null;
        if (staff && (pass==null || pass.session()!=session))
            throw new IllegalArgumentException("Expired pass or wrong meal. Ask for a new pass.");
        long verifier=staff?repo.staff(user):0;
        var resident=repo.eligible(session,user,staff?pass.student():null);
        var time=check(window);
        if (staff && !time.isBefore(pass.until())) throw new IllegalArgumentException("Pass expired.");
        // A staff scan creates an already consumed receipt, never replacing the shared counter QR.
        long qr=staff?repo.record(session,verifier,hash(token),time,pass.until(),true)
                :repo.counter(session,hash(token),time);
        repo.collect(session,resident.id(),qr,null,null,time);
        audit.audit(user,staff?"PASS_SCANNED":"COUNTER_SCANNED","QR",qr);
        return window.meal()+" collected · "+resident.name()+" · "+resident.roll();
    }

    @Transactional
    public String manual(long user,long session,long student,String reason) {
        if (reason==null || reason.isBlank() || reason.length()>500)
            throw new IllegalArgumentException("Enter a verification reason (up to 500 characters).");
        var window=repo.lock(session);
        long staff=repo.staff(user);
        var resident=repo.eligible(session,user,student);
        repo.collect(session,student,null,staff,reason.strip(),check(window));
        audit.audit(user,"MANUAL_COLLECTION","MEAL_SESSION",session);
        return window.meal()+" collected · "+resident.name()+" · "+resident.roll();
    }
}
