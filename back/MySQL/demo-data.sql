-- 在 Flyway V2 已完成的本地开发或验收库中执行。
-- 重复执行会保留已有账号和工单。使用同一会话执行整份脚本。
-- 统一比较所用排序规则，兼容不同默认排序规则的现有数据库。
SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci;
START TRANSACTION;

INSERT INTO building (building_name)
SELECT seed.name FROM (
    SELECT '实训楼A' AS name UNION ALL SELECT '实训楼B' UNION ALL SELECT '实训楼C'
) seed
WHERE NOT EXISTS (SELECT 1 FROM building WHERE building_name = seed.name COLLATE utf8mb4_unicode_ci);

INSERT INTO class (building_id, class_name, computer_total, computer_enable, computer_disable)
SELECT b.building_id, seed.room_name, seed.capacity, seed.capacity, 0
FROM (
    SELECT '实训楼A' AS building_name, 'A201' AS room_name, 50 AS capacity
    UNION ALL SELECT '实训楼A', 'A203', 55
    UNION ALL SELECT '实训楼A', 'A303', 60
    UNION ALL SELECT '实训楼A', 'A310', 30
    UNION ALL SELECT '实训楼A', 'A505', 45
    UNION ALL SELECT '实训楼A', 'A603', 50
    UNION ALL SELECT '实训楼B', 'B301', 60
    UNION ALL SELECT '实训楼B', 'B401', 60
    UNION ALL SELECT '实训楼B', 'B404', 80
    UNION ALL SELECT '实训楼B', 'B606', 70
    UNION ALL SELECT '实训楼C', 'C201', 49
    UNION ALL SELECT '实训楼C', 'C401', 60
) seed
JOIN (SELECT building_name, MIN(building_id) AS building_id FROM building GROUP BY building_name) b
    ON b.building_name = seed.building_name COLLATE utf8mb4_unicode_ci
WHERE NOT EXISTS (
    SELECT 1 FROM class WHERE building_id = b.building_id AND class_name = seed.room_name COLLATE utf8mb4_unicode_ci
);

-- 两个本地演示账号的密码均为 RepairDemo#2026。
INSERT INTO administrator (admin_name, admin_phone, admin_email, admin_password, role_id)
SELECT seed.name, seed.phone, seed.email, seed.password_hash, r.role_id
FROM (
    SELECT '演示超级管理员' AS name, '19900000001' AS phone, 'super@repair.example' AS email,
           '$2a$10$ZOw7KZrAwvNXaOQoHYZTbuItrJWT2zKaV99LA5WLsaq78Gz98EtLW' AS password_hash, 'SUPER_ADMIN' AS role_name
    UNION ALL SELECT '演示维修员', '19900000002', 'tech@repair.example',
           '$2a$10$.5eLNLt5HXNMQPC5nqjbauyqNzIuEVHsKerpKXmWI0CpJBBlVkXR2', 'ADMIN'
) seed
JOIN (SELECT role_name, MIN(role_id) AS role_id FROM role GROUP BY role_name) r ON r.role_name = seed.role_name COLLATE utf8mb4_unicode_ci
WHERE NOT EXISTS (SELECT 1 FROM administrator WHERE admin_phone = seed.phone COLLATE utf8mb4_unicode_ci);

SET @repair_demo_tech = (
    SELECT a.admin_id FROM administrator a JOIN role r ON r.role_id = a.role_id
    WHERE a.admin_phone = '19900000002' AND a.admin_email = 'tech@repair.example' AND r.role_name = 'ADMIN'
);
SET @repair_demo_reporter = 'reporter@repair.example';

-- 只锁定需要放置工单的教室，同步更新它们的电脑计数。
SET @repair_demo_a201 = (
    SELECT MIN(c.class_id) FROM class c JOIN building b ON b.building_id = c.building_id
    WHERE b.building_name = '实训楼A' AND c.class_name = 'A201'
);
SET @repair_demo_b301 = (
    SELECT MIN(c.class_id) FROM class c JOIN building b ON b.building_id = c.building_id
    WHERE b.building_name = '实训楼B' AND c.class_name = 'B301'
);
SET @repair_demo_c201 = (
    SELECT MIN(c.class_id) FROM class c JOIN building b ON b.building_id = c.building_id
    WHERE b.building_name = '实训楼C' AND c.class_name = 'C201'
);
SELECT class_id FROM class
WHERE class_id IN (@repair_demo_a201, @repair_demo_b301, @repair_demo_c201)
ORDER BY class_id FOR UPDATE;

INSERT INTO orders (problem, computer_number, class_id, building_id, status, submit_time,
                    admin_id, user_name, user_phone, user_email)
SELECT sample.problem, sample.computer_number, c.class_id, c.building_id, sample.status,
       UTC_TIMESTAMP() - INTERVAL sample.hours_ago HOUR, sample.admin_id,
       a.admin_name, '19900000003', @repair_demo_reporter
FROM (
    SELECT '【演示】显示器黑屏，主机电源正常' AS problem, 1 AS computer_number,
           @repair_demo_a201 AS class_id, 0 AS status, 1 AS hours_ago, NULL AS admin_id
    UNION ALL SELECT '【演示】电脑开机后卡在启动界面', 2, @repair_demo_a201, 0, 3, NULL
    UNION ALL SELECT '【演示】键盘部分按键失灵', 3, @repair_demo_b301, 1, 5, @repair_demo_tech
    UNION ALL SELECT '【演示】网络连接反复中断', 4, @repair_demo_c201, 1, 6, @repair_demo_tech
) sample
JOIN class c ON c.class_id = sample.class_id AND c.computer_total >= sample.computer_number
LEFT JOIN administrator a ON a.admin_id = sample.admin_id
WHERE (sample.status = 0 OR sample.admin_id IS NOT NULL)
  AND NOT EXISTS (
    SELECT 1 FROM orders o WHERE o.class_id = c.class_id AND o.computer_number = sample.computer_number
  )
  AND NOT EXISTS (
    SELECT 1 FROM complete_order h WHERE h.user_email = @repair_demo_reporter COLLATE utf8mb4_unicode_ci AND h.problem = sample.problem COLLATE utf8mb4_unicode_ci
  );

-- 历史工单也使用 orders 分配的 ID，避免占用下一张待修工单的编号。
INSERT INTO orders (problem, computer_number, class_id, building_id, status, submit_time,
                    admin_id, user_name, user_phone, user_email)
SELECT '【演示】显示器花屏', 5, c.class_id, c.building_id, 1, UTC_TIMESTAMP() - INTERVAL 2 DAY,
       @repair_demo_tech, a.admin_name, '19900000003', @repair_demo_reporter
FROM class c
JOIN administrator a ON a.admin_id = @repair_demo_tech
WHERE c.class_id = @repair_demo_b301 AND c.computer_total >= 5 AND @repair_demo_tech IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM orders WHERE class_id = c.class_id AND computer_number = 5)
  AND NOT EXISTS (
    SELECT 1 FROM complete_order WHERE user_email = @repair_demo_reporter COLLATE utf8mb4_unicode_ci AND problem = '【演示】显示器花屏'
  );
SET @repair_demo_completed_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

INSERT INTO complete_order (order_id, problem, remark, admin_id, complete_time, class_id, building_id,
                            computer_number, submit_time, user_name, user_phone, user_email)
SELECT order_id, problem, '更换显示线并复测，画面已恢复正常。', admin_id, submit_time + INTERVAL 2 HOUR,
       class_id, building_id, computer_number, submit_time, user_name, user_phone, user_email
FROM orders WHERE order_id = @repair_demo_completed_id;
DELETE FROM orders WHERE order_id = @repair_demo_completed_id;

UPDATE class c
LEFT JOIN (SELECT class_id, COUNT(*) AS pending_count FROM orders GROUP BY class_id) pending
    ON pending.class_id = c.class_id
SET c.computer_disable = COALESCE(pending.pending_count, 0),
    c.computer_enable = c.computer_total - COALESCE(pending.pending_count, 0)
WHERE c.class_id IN (@repair_demo_a201, @repair_demo_b301, @repair_demo_c201);

COMMIT;
