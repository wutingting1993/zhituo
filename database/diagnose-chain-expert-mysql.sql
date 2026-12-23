-- 在 ClickHouse 排查结果已得到专家 ID 后，到 zhituo 配置库核对名称和负责人。
-- 将下方占位值替换为实际专家 ID。该脚本只包含 SELECT。

SELECT agent_id, task_name, created_by AS owner_id, expert_user_name AS owner_name
FROM operation_task
WHERE agent_id = '替换为专家ID'
ORDER BY NULLIF(task_name, '') IS NULL, task_name, created_by, expert_user_name;
