SELECT format('CREATE DATABASE %I', databases.name)
FROM (VALUES
    ('janus_authorization_dev'),
    ('janus_identity_dev'),
    ('janus_tenancy_dev'),
    ('janus_registry_dev'),
    ('janus_logging_dev')
) AS databases(name)
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = databases.name)
\gexec
