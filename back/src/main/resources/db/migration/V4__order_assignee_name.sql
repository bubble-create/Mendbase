ALTER TABLE orders
  MODIFY user_name VARCHAR(50) NULL COMMENT '接单管理员姓名',
  ADD legacy_reporter_name VARCHAR(50) NULL COMMENT '迁移前的报修人姓名';

ALTER TABLE complete_order
  MODIFY user_name VARCHAR(50) NULL COMMENT '接单管理员姓名',
  ADD legacy_reporter_name VARCHAR(50) NULL COMMENT '迁移前的报修人姓名';

UPDATE orders SET legacy_reporter_name = user_name;
UPDATE complete_order SET legacy_reporter_name = user_name;

UPDATE orders o
LEFT JOIN administrator a ON a.admin_id = o.admin_id
SET o.user_name = CASE WHEN o.status = 1 THEN a.admin_name ELSE NULL END;

UPDATE complete_order o
LEFT JOIN administrator a ON a.admin_id = o.admin_id
SET o.user_name = a.admin_name;
