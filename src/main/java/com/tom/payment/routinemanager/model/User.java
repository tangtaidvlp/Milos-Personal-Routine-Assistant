package com.tom.payment.routinemanager.model;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import java.util.ArrayList;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String username;
    private String email;
    private boolean onboardCompleted = false;

    /** IANA zone id from the device (F020); null until the UI sends it, then the server zone is used. */
    @JsonIgnore
    @Column(name = "time_zone", length = 64)
    private String timeZone;

    /** Registration instant (F020); null for users from before F020. */
    @JsonIgnore
    @Column(name = "created_at")
    private Instant createdAt;

    @JsonIgnore
    @Column(name = "password_hash")
    private String passwordHash;

    @JsonManagedReference
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<DefaultRoutine> defaultRoutines = new ArrayList<>();

    public User(String username, String email) {
        this.username = username;
        this.email = email;
    }

}
