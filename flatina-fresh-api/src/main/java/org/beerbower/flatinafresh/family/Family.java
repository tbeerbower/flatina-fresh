package org.beerbower.flatinafresh.family;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * A household. Its members share one meal plan. A personal family is the hidden one-person plan of an independent
 * member: it is never shown as a family, and it is kept while its owner is in a real family.
 */
@Entity
@Table(name = "family")
@Getter
@Setter
public class Family {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private Long createdBy;
    private boolean personal;
    /** The family admin (renames it, removes members, hands the role on). Null for a personal family. */
    private Long adminId;
    private LocalDateTime createdAt = LocalDateTime.now();
}
