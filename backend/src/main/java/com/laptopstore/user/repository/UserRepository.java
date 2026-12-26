package com.laptopstore.user.repository;

import com.laptopstore.user.api.LoginAccount;
import com.laptopstore.user.entity.User;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface UserRepository extends Repository<User, Long> {
    User save(User user);

    User saveAndFlush(User user);

    Optional<User> findById(Long id);

    @Query("select u from User u where lower(trim(u.email)) = lower(trim(:email))")
    Optional<User> findByEmail(String email);

    // A projection keeps the initial read out of the persistence context before SELECT FOR UPDATE.
    @Query("""
            select new com.laptopstore.user.api.LoginAccount(u.id, u.passwordHash, u.deletedAt is null)
            from User u where lower(trim(u.email)) = lower(trim(:email))
            """)
    Optional<LoginAccount> findLoginSnapshot(String email);

    @Query("""
            select u from User u
            where lower(trim(u.email)) = lower(trim(:email)) and u.deletedAt is null
            """)
    Optional<User> findForLogin(String email);

    @Query("select u from User u where u.deletedAt is null")
    List<User> findAll();

    @Query("""
            select u from User u
            where (:status = 'ALL' or (:status = 'ACTIVE' and u.deletedAt is null)
                    or (:status = 'DELETED' and u.deletedAt is not null))
              and (:term = '' or locate(lower(:term), lower(u.email)) > 0
                    or locate(lower(:term), lower(u.fullName)) > 0)
            """)
    Page<User> search(String term, String status, Pageable paging);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(Long id);
}
