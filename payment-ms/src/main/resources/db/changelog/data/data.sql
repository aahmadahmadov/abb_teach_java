INSERT INTO payments (id, account_id, account_number, amount, currency, description, status, created_at, updated_at, version) VALUES
    (1, 1, 'AZ0000000000000001', 25.50, 'AZN', 'Mobil operator', 'COMPLETED', now() - interval '14 days', now(), 0),
    (2, 1, 'AZ0000000000000001', 120.00, 'AZN', 'Kommunal xidmət', 'COMPLETED', now() - interval '13 days', now(), 0),
    (3, 2, 'AZ0000000000000002', 15.99, 'USD', 'Netflix abunəliyi', 'COMPLETED', now() - interval '13 days', now(), 0),
    (4, 3, 'AZ0000000000000003', 40.00, 'AZN', 'İnternet', 'COMPLETED', now() - interval '12 days', now(), 0),
    (5, 5, 'AZ0000000000000005', 350.00, 'AZN', 'Kirayə haqqı', 'COMPLETED', now() - interval '11 days', now(), 0),
    (6, 7, 'AZ0000000000000007', 89.90, 'EUR', 'Aviabilet', 'COMPLETED', now() - interval '10 days', now(), 0),
    (7, 8, 'AZ0000000000000008', 1200.00, 'AZN', 'Avadanlıq alışı', 'COMPLETED', now() - interval '9 days', now(), 0),
    (8, 1, 'AZ0000000000000001', 64.30, 'AZN', 'Market', 'COMPLETED', now() - interval '8 days', now(), 0),
    (9, 3, 'AZ0000000000000003', 12.00, 'AZN', 'Taksi', 'COMPLETED', now() - interval '8 days', now(), 0),
    (10, 5, 'AZ0000000000000005', 75.00, 'AZN', 'Qaz', 'COMPLETED', now() - interval '7 days', now(), 0),
    (11, 2, 'AZ0000000000000002', 49.00, 'USD', 'Onlayn kurs', 'COMPLETED', now() - interval '6 days', now(), 0),
    (12, 7, 'AZ0000000000000007', 30.00, 'EUR', 'Otel bronu', 'COMPLETED', now() - interval '6 days', now(), 0),
    (13, 8, 'AZ0000000000000008', 450.00, 'AZN', 'Sığorta', 'COMPLETED', now() - interval '5 days', now(), 0),
    (14, 1, 'AZ0000000000000001', 8.00, 'AZN', 'Kafe', 'COMPLETED', now() - interval '4 days', now(), 0),
    (15, 5, 'AZ0000000000000005', 210.75, 'AZN', 'Elektrik', 'COMPLETED', now() - interval '4 days', now(), 0),
    (16, 3, 'AZ0000000000000003', 95.40, 'AZN', 'Aptek', 'COMPLETED', now() - interval '3 days', now(), 0),
    (17, 8, 'AZ0000000000000008', 60.00, 'AZN', NULL, 'COMPLETED', now() - interval '2 days', now(), 0),
    (18, 7, 'AZ0000000000000007', 18.50, 'EUR', 'Muzey bileti', 'COMPLETED', now() - interval '2 days', now(), 0),
    (19, 2, 'AZ0000000000000002', 5.00, 'USD', 'Bulud yaddaşı', 'COMPLETED', now() - interval '1 day', now(), 0),
    (20, 5, 'AZ0000000000000005', 33.20, 'AZN', 'Su', 'COMPLETED', now() - interval '3 hours', now(), 0)
ON CONFLICT (id) DO NOTHING;

SELECT setval(pg_get_serial_sequence('payments', 'id'), (SELECT MAX(id) FROM payments));
