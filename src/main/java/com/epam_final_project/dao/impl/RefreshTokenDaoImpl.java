package com.epam_final_project.dao.impl;

import com.epam_final_project.dao.RefreshTokenDao;
import com.epam_final_project.domain.RefreshToken;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Repository
public class RefreshTokenDaoImpl implements RefreshTokenDao {

    @PersistenceContext
    private EntityManager em;

    @Override
    @Transactional
    public void save(RefreshToken refreshToken) {
        if (refreshToken.getId() == null) {
            em.persist(refreshToken);
            log.debug("Created refresh token for user: {}", refreshToken.getUsername());
        } else {
            em.merge(refreshToken);
            log.debug("Updated refresh token for user: {}", refreshToken.getUsername());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RefreshToken> findByTokenHash(String tokenHash) {
        String jpql = "SELECT rt FROM RefreshToken rt WHERE rt.tokenHash = :tokenHash";
        TypedQuery<RefreshToken> query = em.createQuery(jpql, RefreshToken.class)
                .setParameter("tokenHash", tokenHash);
        return query.getResultStream().findFirst();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RefreshToken> findByUsername(String username) {
        String jpql = "SELECT rt FROM RefreshToken rt WHERE rt.username = :username";
        TypedQuery<RefreshToken> query = em.createQuery(jpql, RefreshToken.class)
                .setParameter("username", username);
        return query.getResultList();
    }

    @Override
    @Transactional
    public void deleteByUsername(String username) {
        String jpql = "DELETE FROM RefreshToken rt WHERE rt.username = :username";
        int deleted = em.createQuery(jpql).setParameter("username", username).executeUpdate();
        log.debug("Deleted {} refresh tokens for user: {}", deleted, username);
    }

    @Override
    @Transactional
    public void deleteExpiredTokens(LocalDateTime now) {
        String jpql = "DELETE FROM RefreshToken rt WHERE rt.expiry < :now";
        int deleted = em.createQuery(jpql).setParameter("now", now).executeUpdate();
        if (deleted > 0) {
            log.debug("Deleted {} expired refresh tokens", deleted);
        }
    }
}