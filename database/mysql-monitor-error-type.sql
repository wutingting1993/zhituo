CREATE TABLE monitor_error_type (
    id CHAR(16) NOT NULL COMMENT '错误类型标识',
    name VARCHAR(64) NOT NULL COMMENT '结果分布中的错误类型名称',
    expression VARCHAR(512) NOT NULL COMMENT '匹配入口错误信息的 RE2 表达式',
    priority INT NOT NULL COMMENT '数值小的先匹配，同值按标识升序',
    enabled TINYINT(1) NOT NULL COMMENT '是否参与错误分类',
    PRIMARY KEY (id),
    UNIQUE KEY uk_monitor_error_type_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='技能运行错误类型';
