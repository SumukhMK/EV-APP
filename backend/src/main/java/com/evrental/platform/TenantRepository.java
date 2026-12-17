package com.evrental.platform;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {
    interface MobilityOption {
        UUID getId();
        String getName();
    }

    Slice<MobilityOption> findByStatusOrderByNameAscIdAsc(
            String status, Pageable pageable);

    /**
     * The same list with one tenant held back. The platform's own tenant is
     * not a fleet anybody rides with — it exists so super admins are users
     * like any other — but it is a tenant like any other, so a plain status
     * filter offered it as a bookable fleet.
     */
    Slice<MobilityOption> findByStatusAndSlugNotIgnoreCaseOrderByNameAscIdAsc(
            String status, String excludedSlug, Pageable pageable);

    /**
     * Written out rather than derived, for the same reason as
     * {@code UserRepository.findByEmailIgnoreCase}: V001 indexes
     * {@code lower(slug)}, and the derived form would render
     * {@code UPPER(slug) = UPPER(?)} and miss it.
     */
    @Query("select t from Tenant t where lower(t.slug) = lower(:slug)")
    Optional<Tenant> findBySlugIgnoreCase(@Param("slug") String slug);

    /** Same lower() reasoning as findBySlugIgnoreCase — V033 indexes lower(domain). */
    @Query("select t from Tenant t where lower(t.domain) = lower(:domain)")
    Optional<Tenant> findByDomainIgnoreCase(@Param("domain") String domain);
}
