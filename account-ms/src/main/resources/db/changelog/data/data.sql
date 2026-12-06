INSERT INTO users (id, first_name, last_name, email, password, role, created_at, updated_at, version) VALUES
    (1, 'Admin', 'Adminov', 'admin@bank.az', '$2a$10$oQkulLDRu51RBr5t789.I.exbH56GpXMMCybS.nGgw8iHVQwa/DeW', 'ADMIN', now(), now(), 0),
    (2, 'Aysel', 'Məmmədova', 'aysel@bank.az', '$2a$10$oQkulLDRu51RBr5t789.I.exbH56GpXMMCybS.nGgw8iHVQwa/DeW', 'USER', now(), now(), 0),
    (3, 'Murad', 'Əliyev', 'murad@bank.az', '$2a$10$oQkulLDRu51RBr5t789.I.exbH56GpXMMCybS.nGgw8iHVQwa/DeW', 'USER', now(), now(), 0),
    (4, 'Leyla', 'Hüseynova', 'leyla@bank.az', '$2a$10$oQkulLDRu51RBr5t789.I.exbH56GpXMMCybS.nGgw8iHVQwa/DeW', 'USER', now(), now(), 0),
    (5, 'Tural', 'Quliyev', 'tural@bank.az', '$2a$10$oQkulLDRu51RBr5t789.I.exbH56GpXMMCybS.nGgw8iHVQwa/DeW', 'USER', now(), now(), 0);

INSERT INTO accounts (id, account_number, currency, balance, status, user_id, created_at, updated_at, version) VALUES
    (1, 'AZ0000000000000001', 'AZN', 1500.00, 'ACTIVE', 2, now(), now(), 0),
    (2, 'AZ0000000000000002', 'USD', 300.00, 'ACTIVE', 2, now(), now(), 0),
    (3, 'AZ0000000000000003', 'AZN', 820.50, 'ACTIVE', 3, now(), now(), 0),
    (4, 'AZ0000000000000004', 'EUR', 120.00, 'BLOCKED', 3, now(), now(), 0),
    (5, 'AZ0000000000000005', 'AZN', 5000.00, 'ACTIVE', 4, now(), now(), 0),
    (6, 'AZ0000000000000006', 'USD', 0.00, 'CLOSED', 4, now(), now(), 0),
    (7, 'AZ0000000000000007', 'EUR', 640.00, 'ACTIVE', 5, now(), now(), 0),
    (8, 'AZ0000000000000008', 'AZN', 10000.00, 'ACTIVE', 1, now(), now(), 0);

SELECT setval(pg_get_serial_sequence('users', 'id'), (SELECT MAX(id) FROM users));
SELECT setval(pg_get_serial_sequence('accounts', 'id'), (SELECT MAX(id) FROM accounts));
