-- The audit log and the price history were only written; nothing in the service, its clients or its reports reads them.
DROP TABLE service_audit_log;
DROP TABLE catalog_price_history;
