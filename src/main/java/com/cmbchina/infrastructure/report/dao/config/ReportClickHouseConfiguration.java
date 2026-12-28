package com.cmbchina.infrastructure.report.dao.config;

import com.cmbchina.infrastructure.report.dao.mapper.ReportClickHouseMapper;
import com.cmbchina.infrastructure.report.dao.mapper.ContactTraceMapper;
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

/** 注册报表专用的 ClickHouse Mapper 会话。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.report.mock-enabled", havingValue = "false", matchIfMissing = true)
public class ReportClickHouseConfiguration {
    @Bean
    public ReportClickHouseSession reportClickHouseSession(@Value("${app.monitor.clickhouse-jdbc-url:}") String url,
            @Value("${app.monitor.clickhouse-user:default}") String user, @Value("${app.monitor.clickhouse-password:}") String password)
            throws IOException {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        dataSource.setDriverClassName("com.clickhouse.jdbc.ClickHouseDriver");

        Environment environment = new Environment("reportClickHouse", new SpringManagedTransactionFactory(), dataSource);
        org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        ClassPathResource mapper = new ClassPathResource("clickhouse/ReportClickHouseMapper.xml");
        try (InputStream input = mapper.getInputStream()) {
            new XMLMapperBuilder(input, configuration, mapper.getPath(), configuration.getSqlFragments()).parse();
        }
        ClassPathResource traceMapper = new ClassPathResource("clickhouse/ContactTraceMapper.xml");
        try (InputStream input = traceMapper.getInputStream()) {
            new XMLMapperBuilder(input, configuration, traceMapper.getPath(), configuration.getSqlFragments()).parse();
        }
        return new ReportClickHouseSession(new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(configuration)));
    }

    @Bean
    public ReportClickHouseMapper reportClickHouseMapper(ReportClickHouseSession session) {
        return session.template.getMapper(ReportClickHouseMapper.class);
    }

    /** 注册接触追踪专用查询。 */
    @Bean
    public ContactTraceMapper contactTraceMapper(ReportClickHouseSession session) {
        return session.template.getMapper(ContactTraceMapper.class);
    }

    static final class ReportClickHouseSession {
        private final SqlSessionTemplate template;

        private ReportClickHouseSession(SqlSessionTemplate template) {
            this.template = template;
        }
    }
}
