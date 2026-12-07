package com.rehome.rehome.repository;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Locks the @Index declarations added for the hot queries, with the table/column each one must cover.
 * Keep in sync with scripts/2026-12-07_performance_indexes.sql (same index names).
 */
@DataJpaTest
class PerformanceIndexSchemaTest {

    @Autowired EntityManager em;

    @Test
    void performanceIndexesAreCreatedOnTheExpectedTablesAndLeadingColumns() {
        assertIndex("idx_wallet_transactions_wallet_created", "wallet_transactions", "wallet_id");
        assertIndex("idx_payments_vnp_txn_ref", "payments", "vnp_txn_ref");
        assertIndex("idx_consignment_forms_member_status", "consignment_forms", "member_id");
        assertIndex("idx_consignment_forms_warehouse_status", "consignment_forms", "warehouse_id");
        assertIndex("idx_consignment_receipts_form_created", "consignment_receipts", "consignment_form_id");
        assertIndex("idx_follows_organization", "follows", "organization_id");
        assertIndex("idx_shipping_addresses_member", "shipping_addresss", "member_id");
        assertIndex("idx_orders_warehouse_status", "orders", "warehouse_id");
        assertIndex("idx_orders_status_auto_complete", "orders", "status");
    }

    @SuppressWarnings("unchecked")
    private void assertIndex(String indexName, String table, String leadingColumn) {
        List<Object[]> rows = em.createNativeQuery(
                        "select lower(ic.table_name), lower(ic.column_name) "
                                + "from information_schema.index_columns ic "
                                + "where lower(ic.index_name) = :name and ic.ordinal_position = 1")
                .setParameter("name", indexName)
                .getResultList();
        assertThat(rows).as("index %s", indexName).hasSize(1);
        assertThat(rows.get(0)[0]).as("table of %s", indexName).isEqualTo(table);
        assertThat(rows.get(0)[1]).as("leading column of %s", indexName).isEqualTo(leadingColumn);
    }
}
