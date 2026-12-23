package com.hanchi.settlement;

import com.hanchi.common.config.TimeConfig;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.StepContribution;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.batch.infrastructure.item.database.JdbcPagingItemReader;
import org.springframework.batch.infrastructure.item.database.Order;
import org.springframework.batch.infrastructure.item.database.builder.JdbcPagingItemReaderBuilder;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.SingleColumnRowMapper;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 계좌별 마감, 대사, 종료 순서로 실행한다. 어디서 멈췄는지는 Spring Batch가 MySQL에 기록하므로,
 * 도중에 죽으면 끝난 단계는 건너뛰고 계좌별 마감은 마지막으로 커밋한 1,000개 다음부터 이어 간다.
 */
@Configuration
class SettlementJobConfig {

    static final String DATE = "businessDate";
    static final String ATTEMPT = "attempt";
    static final int CHUNK_SIZE = 1_000;

    @Bean
    Job settlementJob(JobRepository jobRepository, Step closeAccountsStep, Step reconcileStep, Step finishStep) {
        return new JobBuilder("settlement", jobRepository)
                .start(closeAccountsStep)
                .next(reconcileStep)
                .next(finishStep)
                .build();
    }

    @Bean
    Step closeAccountsStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
            JdbcPagingItemReader<Long> accountIdReader, ItemWriter<Long> closingWriter) {
        return new StepBuilder("closeAccounts", jobRepository)
                .<Long, Long>chunk(CHUNK_SIZE)
                .transactionManager(transactionManager)
                .reader(accountIdReader)
                .writer(closingWriter)
                .build();
    }

    @Bean
    @StepScope
    JdbcPagingItemReader<Long> accountIdReader(DataSource dataSource,
            @Value("#{jobParameters['" + DATE + "']}") LocalDate date) throws Exception {
        return new JdbcPagingItemReaderBuilder<Long>()
                .name("accountId")
                .dataSource(dataSource)
                .selectClause("id")
                .fromClause("account")
                .whereClause(DailyClosing.TARGET_ACCOUNTS)
                .parameterValues(Map.of("nextDate", date.plusDays(1)))
                .sortKeys(Map.of("id", Order.ASCENDING))
                .rowMapper(new SingleColumnRowMapper<>(Long.class))
                .pageSize(CHUNK_SIZE)
                .build();
    }

    @Bean
    @StepScope
    ItemWriter<Long> closingWriter(DailyClosing closing, @Value("#{jobParameters['" + DATE + "']}") LocalDate date) {
        return accountIds -> closing.close(date, List.copyOf(accountIds.getItems()));
    }

    @Bean
    Step reconcileStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
            Reconciliation reconciliation) {
        return new StepBuilder("reconcile", jobRepository).tasklet((contribution, context) -> {
            reconciliation.check(date(contribution));
            return RepeatStatus.FINISHED;
        }, transactionManager).build();
    }

    @Bean
    Step finishStep(JobRepository jobRepository, PlatformTransactionManager transactionManager,
            Reconciliation reconciliation, Clock clock) {
        return new StepBuilder("finish", jobRepository).tasklet((contribution, context) -> {
            reconciliation.finish(date(contribution), TimeConfig.now(clock));
            return RepeatStatus.FINISHED;
        }, transactionManager).build();
    }

    private static LocalDate date(StepContribution contribution) {
        return contribution.getStepExecution().getJobExecution().getJobParameters().getLocalDate(DATE);
    }
}
