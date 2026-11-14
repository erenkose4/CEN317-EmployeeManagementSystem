package tr.edu.cu.ems.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Transaction-local metadata for the automatic leave-balance ledger. */
@Component
public class DatabaseOperationContext {
    private final JdbcTemplate db;
    public DatabaseOperationContext(JdbcTemplate db) { this.db=db; }
    public void set(Long actor,String operation) {
        if(!TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("Database context requires an active transaction");
        db.queryForObject("select set_config('ems.actor_id',?,true)",String.class,actor.toString());
        db.queryForObject("select set_config('ems.operation',?,true)",String.class,operation);
    }
}
