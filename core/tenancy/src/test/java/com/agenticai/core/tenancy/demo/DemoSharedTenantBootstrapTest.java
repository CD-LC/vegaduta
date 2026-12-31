package com.agenticai.core.tenancy.demo;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agenticai.core.tenancy.Tenant;
import com.agenticai.core.tenancy.TenantRepository;
import com.agenticai.core.tenancy.TenantSchemaMigrator;
import com.agenticai.core.tenancy.TenantStatus;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import javax.sql.DataSource;

/** A request that arrives while the shared demo schema is still migrating must not use it. */
class DemoSharedTenantBootstrapTest {

    private final TenantRepository tenants = mock(TenantRepository.class);
    private final DemoSessionRecorder recorder = mock(DemoSessionRecorder.class);
    private final TenantSchemaMigrator migrator = mock(TenantSchemaMigrator.class);
    private final DemoSharedTenantBootstrap bootstrap =
            new DemoSharedTenantBootstrap(
                    tenants, recorder, migrator, mock(DataSource.class), "realm", "demo_shared");

    private Tenant existing(TenantStatus status, Instant createdAt) {
        Tenant tenant = mock(Tenant.class);
        when(tenant.getId()).thenReturn(UUID.randomUUID());
        when(tenant.getStatus()).thenReturn(status);
        when(tenant.getCreatedAt()).thenReturn(createdAt);
        when(tenants.findBySchemaName("demo_shared")).thenReturn(Optional.of(tenant));
        return tenant;
    }

    @Test
    void anActiveTenantIsReturned() {
        Tenant tenant = existing(TenantStatus.ACTIVE, Instant.now());
        assertSame(tenant, bootstrap.getOrCreate());
    }

    @Test
    void aTenantStillProvisioningIsRefusedWithoutMigrating() {
        existing(TenantStatus.PROVISIONING, Instant.now());
        assertThrows(DemoSandboxUnavailableException.class, bootstrap::getOrCreate);
        verify(migrator, never()).migrate(any());
    }

    @Test
    void anAbandonedProvisioningIsFinished() {
        Tenant tenant = existing(TenantStatus.PROVISIONING, Instant.now().minusSeconds(3600));
        Tenant active = mock(Tenant.class);
        when(recorder.activateSharedDemoTenant(tenant.getId())).thenReturn(active);
        assertSame(active, bootstrap.getOrCreate());
        verify(migrator).migrate("demo_shared");
    }
}
