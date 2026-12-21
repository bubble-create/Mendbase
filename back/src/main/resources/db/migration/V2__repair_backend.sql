ALTER TABLE administrator MODIFY admin_password VARCHAR(100) NOT NULL,
  ADD token_version BIGINT NOT NULL DEFAULT 0,
  ADD UNIQUE KEY uq_admin_phone (admin_phone);

INSERT INTO role (role_id, role_name)
SELECT COALESCE(MAX(role_id), 0) + 1, 'SUPER_ADMIN' FROM role
HAVING COUNT(CASE WHEN role_name = 'SUPER_ADMIN' THEN 1 END) = 0;

INSERT INTO role (role_id, role_name)
SELECT COALESCE(MAX(role_id), 0) + 1, 'ADMIN' FROM role
HAVING COUNT(CASE WHEN role_name = 'ADMIN' THEN 1 END) = 0;

ALTER TABLE orders ADD UNIQUE KEY uq_pending_computer (class_id, computer_number),
  ADD FOREIGN KEY (admin_id) REFERENCES administrator(admin_id);
ALTER TABLE complete_order ADD submit_time DATETIME,
  ADD user_name VARCHAR(50), ADD user_phone CHAR(11), ADD user_email VARCHAR(100);

CREATE TABLE attachment (
  id CHAR(36) PRIMARY KEY,
  content_type VARCHAR(40) NOT NULL,
  content MEDIUMBLOB NOT NULL,
  claimed BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB;

CREATE VIEW repair_active AS
SELECT order_id, class_id AS room_id, building_id, computer_number, problem,
       user_name, user_phone, user_email, images_path AS attachment_id,
       CASE status WHEN 0 THEN 'OPEN' WHEN 1 THEN 'ACCEPTED' END AS status,
       admin_id, submit_time, CAST(NULL AS DATETIME) AS complete_time, CAST(NULL AS CHAR) AS remark
FROM orders;

CREATE VIEW repair_history AS
SELECT order_id, class_id AS room_id, building_id, computer_number, problem,
       user_name, user_phone, user_email, image_path AS attachment_id, 'COMPLETED' AS status,
       admin_id, submit_time, complete_time, remark FROM complete_order;
