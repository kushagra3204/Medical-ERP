package com.medorchest.user.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
@Data
@SQLDelete(sql = "UPDATE users SET is_active = false, deleted_at = now() WHERE id=?")
@SQLRestriction("is_active = true")
public class User {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Email
    private String email;
    private String mobile;

    @Column(name = "pending_email")
    private String pendingEmail;

    @Column(name = "pending_mobile")
    private String pendingMobile;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified = false;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @Column(name= "is_active", nullable = false)
    private boolean isActive = true;

    @Column(name = "deletion_reason")
    private String deletionReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}