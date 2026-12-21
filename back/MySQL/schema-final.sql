-- =====================================================================
-- 机房报修系统 数据库最终完整版（schema）
-- 由 Flyway 迁移 V1__repair_schema.sql
--              V2__repair_backend.sql
--              V3__order_tracking.sql
--              V4__order_assignee_name.sql
-- 合并而来，等价于迁移全部执行后的最终形态，可直接从零建库。
-- =====================================================================
use repair_v1;
-- ---------------------------------------------------------------
-- 1. 实训楼
-- ---------------------------------------------------------------
CREATE TABLE building (
    building_id   INT AUTO_INCREMENT COMMENT '实训楼ID' PRIMARY KEY,
    building_name VARCHAR(50) NOT NULL COMMENT '实训楼名称'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------
-- 2. 实训室（机房）
-- ---------------------------------------------------------------
CREATE TABLE class (
    class_id         INT AUTO_INCREMENT COMMENT '实训室ID' PRIMARY KEY,
    class_name       VARCHAR(50) NOT NULL COMMENT '实训室名称',
    building_id      INT NOT NULL COMMENT '所属实训楼',
    computer_total   INT NOT NULL COMMENT '电脑总数',
    computer_enable  INT NOT NULL COMMENT '可用电脑总数',
    computer_disable INT NOT NULL COMMENT '不可用电脑总数',
    CONSTRAINT class_ibfk_1 FOREIGN KEY (building_id) REFERENCES building (building_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX classes_building_id_FROM_building_building_id ON class (building_id);

-- ---------------------------------------------------------------
-- 3. 角色
-- ---------------------------------------------------------------
CREATE TABLE role (
    role_id   INT NOT NULL COMMENT '角色主键' PRIMARY KEY,
    role_name VARCHAR(50) NOT NULL COMMENT '角色名称'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------
-- 4. 管理员
-- ---------------------------------------------------------------
CREATE TABLE administrator (
    admin_id       INT AUTO_INCREMENT COMMENT '管理员ID' PRIMARY KEY,
    admin_password VARCHAR(100) NOT NULL COMMENT '管理员密码(BCrypt)',
    admin_name     VARCHAR(50)  NOT NULL COMMENT '管理员姓名',
    admin_phone    CHAR(11)     NOT NULL COMMENT '管理员电话',
    role_id        INT          NOT NULL COMMENT '管理员权限',
    admin_email    VARCHAR(255) NOT NULL COMMENT '管理员邮箱',
    token_version  BIGINT       NOT NULL DEFAULT 0 COMMENT '令牌版本，变更后旧token失效',
    UNIQUE KEY uq_admin_phone (admin_phone),
    CONSTRAINT administrator_ibfk_1 FOREIGN KEY (role_id) REFERENCES role (role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX admin_permission_FROM_role_id ON administrator (role_id);

-- ---------------------------------------------------------------
-- 5. 进行中工单
-- ---------------------------------------------------------------
CREATE TABLE orders (
    order_id             INT AUTO_INCREMENT COMMENT '工单ID' PRIMARY KEY,
    problem              TEXT         NOT NULL COMMENT '工单问题',
    computer_number      INT          NOT NULL COMMENT '电脑序号',
    class_id             INT          NOT NULL COMMENT '所属教室ID',
    building_id          INT          NOT NULL COMMENT '所属实训楼ID',
    status               INT          NOT NULL COMMENT '状态(0=OPEN,1=ACCEPTED)',
    submit_time          DATETIME     NOT NULL COMMENT '提交时间',
    images_path          VARCHAR(255) NULL COMMENT '故障图片附件ID',
    admin_id             INT          NULL COMMENT '接手管理员ID',
    user_name            VARCHAR(50)  NULL COMMENT '接单管理员姓名',
    legacy_reporter_name VARCHAR(50)  NULL COMMENT '迁移前的报修人姓名',
    user_phone           CHAR(11)     NOT NULL COMMENT '报修人电话',
    user_email           VARCHAR(100) NOT NULL COMMENT '报修人邮箱',
    tracking_token_hash  BINARY(32)   NULL COMMENT '查询码SHA-256哈希',
    UNIQUE KEY uq_pending_computer (class_id, computer_number),
    CONSTRAINT orders_ibfk_1 FOREIGN KEY (building_id) REFERENCES building (building_id),
    CONSTRAINT orders_ibfk_2 FOREIGN KEY (class_id) REFERENCES class (class_id),
    CONSTRAINT orders_ibfk_3 FOREIGN KEY (admin_id) REFERENCES administrator (admin_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX admin_building_id_FROM_building_building_id ON orders (building_id);
CREATE INDEX admin_class_id_FROM_classes_class_id ON orders (class_id);

-- ---------------------------------------------------------------
-- 6. 已完成工单（归档）
-- ---------------------------------------------------------------
CREATE TABLE complete_order (
    order_id             INT          NOT NULL COMMENT '完成工单ID' PRIMARY KEY,
    problem              TEXT         NOT NULL COMMENT '工单问题',
    remark               TEXT         NOT NULL COMMENT '维修记录',
    admin_id             INT          NOT NULL COMMENT '管理员ID',
    complete_time        DATETIME     NOT NULL COMMENT '完成时间',
    image_path           VARCHAR(255) NULL COMMENT '故障图片附件ID',
    class_id             INT          NOT NULL COMMENT '所属教室ID',
    building_id          INT          NOT NULL COMMENT '所属实训楼ID',
    computer_number      INT          NOT NULL COMMENT '电脑序号',
    submit_time          DATETIME     NULL COMMENT '提交时间',
    user_name            VARCHAR(50)  NULL COMMENT '接单管理员姓名',
    legacy_reporter_name VARCHAR(50)  NULL COMMENT '迁移前的报修人姓名',
    user_phone           CHAR(11)     NULL COMMENT '报修人电话',
    user_email           VARCHAR(100) NULL COMMENT '报修人邮箱',
    tracking_token_hash  BINARY(32)   NULL COMMENT '查询码SHA-256哈希',
    CONSTRAINT complete_order_ibfk_1 FOREIGN KEY (admin_id) REFERENCES administrator (admin_id),
    CONSTRAINT complete_order_ibfk_2 FOREIGN KEY (building_id) REFERENCES building (building_id),
    CONSTRAINT complete_order_ibfk_3 FOREIGN KEY (class_id) REFERENCES class (class_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX complete_orders_admin_id_FROM_admin_admin_id ON complete_order (admin_id);
CREATE INDEX complete_orders_building_id_FROM_building_building_id ON complete_order (building_id);
CREATE INDEX complete_orders_class_id_FROM_class_class_id ON complete_order (class_id);

-- ---------------------------------------------------------------
-- 7. 附件
-- ---------------------------------------------------------------
CREATE TABLE attachment (
    id           CHAR(36)     PRIMARY KEY,
    content_type VARCHAR(40)  NOT NULL,
    content      MEDIUMBLOB   NOT NULL,
    claimed      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------
-- 8. 视图：进行中工单（统一字段名，供查询使用）
-- ---------------------------------------------------------------
CREATE VIEW repair_active AS
SELECT order_id, class_id AS room_id, building_id, computer_number, problem,
       user_name, user_phone, user_email, images_path AS attachment_id,
       CASE status WHEN 0 THEN 'OPEN' WHEN 1 THEN 'ACCEPTED' END AS status,
       admin_id, submit_time, CAST(NULL AS DATETIME) AS complete_time,
       CAST(NULL AS CHAR) AS remark
FROM orders;

-- ---------------------------------------------------------------
-- 9. 视图：已完成工单（统一字段名，供查询使用）
-- ---------------------------------------------------------------
CREATE VIEW repair_history AS
SELECT order_id, class_id AS room_id, building_id, computer_number, problem,
       user_name, user_phone, user_email, image_path AS attachment_id,
       'COMPLETED' AS status, admin_id, submit_time, complete_time, remark
FROM complete_order;

-- ---------------------------------------------------------------
-- 10. 角色初始数据
-- ---------------------------------------------------------------
INSERT INTO role (role_id, role_name) VALUES (1, 'SUPER_ADMIN'), (2, 'ADMIN');
