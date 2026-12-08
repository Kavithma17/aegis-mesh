package com.aegismesh.inventory.catalogue.domain;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/*
 * A group of medicines patients can browse by,
 * e.g. "Pain relief" with slug "pain-relief".
 *
 * The slug is the stable public key used in URLs;
 * the name can change freely.
 */
@Entity
@Table(
        name = "categories",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_category_slug",
                        columnNames = "slug"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 60)
    private String slug;

    @Column(nullable = false, length = 100)
    private String name;
}
