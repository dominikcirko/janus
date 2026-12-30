package janus.identity.user.adapter.out.persistence;

import janus.identity.user.adapter.out.persistence.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import janus.identity.user.domain.type.UserStatus;

import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

public interface JpaUserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmail(String email);
    boolean existsByEmail(String email);

    List<UserEntity> findAllByIdIn(Set<UUID> userIds);

    @Query("""
            select account from UserEntity account
            where account.id in :userIds and account.status = :status
                and (lower(account.email) like :pattern escape '!'
                    or lower(account.displayName) like :pattern escape '!')
            order by lower(account.displayName), lower(account.email), account.id
            """)
    List<UserEntity> searchAccounts(@Param("userIds") Set<UUID> userIds, @Param("pattern") String pattern,
            @Param("status") UserStatus status, Pageable pageable);

    @Query("""
            select account from UserEntity account
            where account.status = :status
                and (lower(account.email) like :pattern escape '!'
                    or lower(account.displayName) like :pattern escape '!')
            order by lower(account.displayName), lower(account.email), account.id
            """)
    List<UserEntity> searchAccounts(@Param("pattern") String pattern, @Param("status") UserStatus status,
            Pageable pageable);

    @Query("""
            select account from UserEntity account
            where account.id not in :excludedUserIds and account.status = :status
                and (lower(account.email) like :pattern escape '!'
                    or lower(account.displayName) like :pattern escape '!')
            order by lower(account.displayName), lower(account.email), account.id
            """)
    List<UserEntity> searchAccountsExcluding(@Param("excludedUserIds") Set<UUID> excludedUserIds,
            @Param("pattern") String pattern, @Param("status") UserStatus status, Pageable pageable);
}
