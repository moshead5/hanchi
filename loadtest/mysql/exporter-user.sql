-- 상태를 읽기만 하는 계정
CREATE USER 'exporter'@'%' IDENTIFIED BY 'loadtest-only' WITH MAX_USER_CONNECTIONS 3;
GRANT PROCESS, REPLICATION CLIENT ON *.* TO 'exporter'@'%';
GRANT SELECT ON performance_schema.* TO 'exporter'@'%';
