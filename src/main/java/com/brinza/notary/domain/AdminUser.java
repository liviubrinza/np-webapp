package com.brinza.notary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "admin_users")
public class AdminUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AdminRole role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "last_login")
    private LocalDateTime lastLogin;

    @Column(name = "is_locked", nullable = false)
    private boolean locked = false;

    @Column(name = "lock_until")
    private LocalDateTime lockUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AdminTheme theme = AdminTheme.LIGHT;

    @Column(name = "totp_enabled", nullable = false)
    private boolean totpEnabled = false;

    // AES-GCM ciphertext (TotpSecretCipher), never the raw Base32 secret.
    @Column(name = "totp_secret")
    private String totpSecret;

    // Last accepted TOTP time step, so the same code can't be replayed within its window.
    @Column(name = "totp_last_step")
    private Long totpLastStep;

    protected AdminUser() {
    }

    public AdminUser(String username, String passwordHash, String fullName, AdminRole role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public AdminRole getRole() {
        return role;
    }

    public void setRole(AdminRole role) {
        this.role = role;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getLastLogin() {
        return lastLogin;
    }

    public void setLastLogin(LocalDateTime lastLogin) {
        this.lastLogin = lastLogin;
    }

    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
    }

    public LocalDateTime getLockUntil() {
        return lockUntil;
    }

    public void setLockUntil(LocalDateTime lockUntil) {
        this.lockUntil = lockUntil;
    }

    public AdminTheme getTheme() {
        return theme;
    }

    public void setTheme(AdminTheme theme) {
        this.theme = theme;
    }

    public boolean isTotpEnabled() {
        return totpEnabled;
    }

    public String getTotpSecret() {
        return totpSecret;
    }

    public Long getTotpLastStep() {
        return totpLastStep;
    }

    public void setTotpLastStep(Long totpLastStep) {
        this.totpLastStep = totpLastStep;
    }

    public void enableTotp(String encryptedSecret, long acceptedStep) {
        this.totpEnabled = true;
        this.totpSecret = encryptedSecret;
        this.totpLastStep = acceptedStep;
    }

    public void disableTotp() {
        this.totpEnabled = false;
        this.totpSecret = null;
        this.totpLastStep = null;
    }
}
