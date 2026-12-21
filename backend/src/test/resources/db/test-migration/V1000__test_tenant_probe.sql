-- Test-only table backing com.niva.backend.support.tenancy.TenantProbe.
-- Loaded only by the test profile (spring.flyway.locations in application-test.yml).
CREATE TABLE test_tenant_probes (
    id          BINARY(16)   NOT NULL,
    hospital_id BINARY(16)   NOT NULL,
    label       VARCHAR(100) NOT NULL,
    CONSTRAINT pk_test_tenant_probes PRIMARY KEY (id),
    CONSTRAINT fk_test_tenant_probes_hospital FOREIGN KEY (hospital_id) REFERENCES hospitals (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
