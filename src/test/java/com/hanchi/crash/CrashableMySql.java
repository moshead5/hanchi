package com.hanchi.crash;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

/** 강제로 종료했다가 같은 데이터와 포트로 다시 켤 수 있는 MySQL */
class CrashableMySql extends MySQLContainer {

    CrashableMySql() throws IOException {
        super("mysql:8.4");
        // 포트를 고정하지 않으면 다시 켤 때 바뀌어, 켜져 있던 서버가 찾지 못한다.
        try (ServerSocket socket = new ServerSocket(0)) {
            setPortBindings(List.of(socket.getLocalPort() + ":" + MYSQL_PORT));
        }
    }

    JdbcClient jdbc() {
        return JdbcClient.create(new DriverManagerDataSource(getJdbcUrl(), getUsername(), getPassword()));
    }

    /** kill -9와 같다. MySQL은 메모리에 있던 것을 파일에 쓰지 못하고 죽는다. */
    void kill() {
        getDockerClient().killContainerCmd(getContainerId()).exec();
    }

    /** 다시 켠다. 접속을 받을 때까지 기다리지 않는다. */
    void restart() {
        getDockerClient().startContainerCmd(getContainerId()).exec();
    }
}
