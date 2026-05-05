package com.medorchest.user.repository;

import com.medorchest.user.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    @Query("SELECT u FROM User u WHERE LOWER(u.email) = LOWER(:identifier) OR u.mobile = :identifier")
    Optional<User> findByIdentifier(String identifier);

    Optional<User> findByEmailOrMobile(String email, String mobile);
}