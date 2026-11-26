package com.abhay.routewarden.management.repository;

import com.abhay.routewarden.management.entity.ApiKey;
import com.abhay.routewarden.management.entity.OrganizationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

    List<ApiKey> findAllByOrganizationIdOrderByCreatedAtDesc(Long organizationId);

    Optional<ApiKey> findByIdAndOrganizationId(Long id, Long organizationId);

    long countByOrganizationIdAndActiveTrue(Long organizationId);

    List<ApiKey> findAllByActiveTrueAndOrganizationStatus(OrganizationStatus status);
}
