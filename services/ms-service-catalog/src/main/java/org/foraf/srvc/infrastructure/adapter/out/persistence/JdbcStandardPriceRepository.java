package org.foraf.srvc.infrastructure.adapter.out.persistence;

import java.sql.Timestamp;
import java.util.UUID;
import org.foraf.srvc.domain.model.StandardPrice;
import org.foraf.srvc.domain.port.out.StandardPriceRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The standard price lives in the single row {@code id = 1}, which the migration always creates. */
@Repository
public class JdbcStandardPriceRepository implements StandardPriceRepository {

    private final JdbcClient jdbc;

    public JdbcStandardPriceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public StandardPrice current() {
        return jdbc.sql("SELECT price, updated_by, updated_at FROM catalog_standard_price WHERE id = 1")
                .query((rs, rowNum) -> new StandardPrice(rs.getBigDecimal("price"), rs.getString("updated_by"),
                        rs.getTimestamp("updated_at").toInstant()))
                .single();
    }

    @Override
    public void replace(StandardPrice price) {
        jdbc.sql("""
                INSERT INTO catalog_price_history (id, previous_price, new_price, performed_by, occurred_at)
                SELECT :id, price, :price, :actor, :at FROM catalog_standard_price WHERE id = 1 FOR UPDATE
                """)
                .param("id", UUID.randomUUID())
                .param("price", price.amount())
                .param("actor", price.updatedBy())
                .param("at", Timestamp.from(price.updatedAt()))
                .update();
        jdbc.sql("UPDATE catalog_standard_price SET price = :price, updated_by = :actor, updated_at = :at WHERE id = 1")
                .param("price", price.amount())
                .param("actor", price.updatedBy())
                .param("at", Timestamp.from(price.updatedAt()))
                .update();
    }
}
