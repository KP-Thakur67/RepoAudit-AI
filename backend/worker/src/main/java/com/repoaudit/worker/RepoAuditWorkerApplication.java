package com.repoaudit.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = {"com.repoaudit.worker", "com.repoaudit.shared"})
@EntityScan(basePackages = {"com.repoaudit.shared.entity"})
@EnableJpaRepositories(basePackages = {"com.repoaudit.shared.repository"})
public class RepoAuditWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(RepoAuditWorkerApplication.class, args);
    }
}