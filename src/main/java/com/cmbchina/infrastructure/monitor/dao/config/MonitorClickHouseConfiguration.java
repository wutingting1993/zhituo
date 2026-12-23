package com.cmbchina.infrastructure.monitor.dao.config;

import com.cmbchina.infrastructure.monitor.dao.mapper.ChainStatisticsMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.SkillRuntimeMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorStatisticsMapper;
import com.cmbchina.infrastructure.monitor.dao.mapper.MonitorTraceMapper;
import java.io.IOException;
import java.io.InputStream;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.EnableAsync;

/** 为监控查询注册独立的 ClickHouse Mapper，保留 MySQL 的自动配置。 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@ConditionalOnProperty(name = "app.monitor.mock-enabled", havingValue = "false", matchIfMissing = true)
public class MonitorClickHouseConfiguration {
    @Bean
    public MonitorClickHouseSession monitorClickHouseSession(@Value("${app.monitor.clickhouse-jdbc-url:}") String url,
            @Value("${app.monitor.clickhouse-user:default}") String user, @Value("${app.monitor.clickhouse-password:}") String password)
            throws IOException {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        dataSource.setDriverClassName("com.clickhouse.jdbc.ClickHouseDriver");

        Environment environment = new Environment("monitorClickHouse", new SpringManagedTransactionFactory(), dataSource);
        org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        parseMapper(configuration, "clickhouse/MonitorStatisticsMapper.xml");
        parseMapper(configuration, "clickhouse/ChainStatisticsMapper.xml");
        parseMapper(configuration, "clickhouse/SkillRuntimeMapper.xml");
        parseMapper(configuration, "clickhouse/MonitorTraceMapper.xml");
        return new MonitorClickHouseSession(new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(configuration)));
    }

    private void parseMapper(org.apache.ibatis.session.Configuration configuration, String path) throws IOException {
        ClassPathResource mapper = new ClassPathResource(path);
        try (InputStream input = mapper.getInputStream()) {
            new XMLMapperBuilder(input, configuration, mapper.getPath(), configuration.getSqlFragments()).parse();
        }
    }

    @Bean
    public MonitorStatisticsMapper monitorStatisticsMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(MonitorStatisticsMapper.class);
    }

    @Bean
    public SkillRuntimeMapper skillRuntimeMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(SkillRuntimeMapper.class);
    }

    @Bean
    public ChainStatisticsMapper chainStatisticsMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(ChainStatisticsMapper.class);
    }

    @Bean
    public MonitorTraceMapper monitorTraceMapper(MonitorClickHouseSession session) {
        return session.template.getMapper(MonitorTraceMapper.class);
    }

    static final class MonitorClickHouseSession {
        private final SqlSessionTemplate template;

        private MonitorClickHouseSession(SqlSessionTemplate template) {
            this.template = template;
        }
    }
}
