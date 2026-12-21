create table building
(
    building_id   int auto_increment comment '实训楼ID'
        primary key,
    building_name varchar(50) not null comment '实训楼名称'
);

create table class
(
    class_id         int auto_increment comment '实训室ID'
        primary key,
    class_name       varchar(50) not null comment '实训室名称',
    building_id      int         not null comment '所属实训楼',
    computer_total   int         not null comment '电脑总数',
    computer_enable  int         not null comment '可用电脑总数',
    computer_disable int         not null comment '不可用电脑总数',
    constraint class_ibfk_1
        foreign key (building_id) references building (building_id)
);

create index classes_building_id_FROM_building_building_id
    on class (building_id);

create table orders
(
    order_id        int auto_increment comment '工单ID'
        primary key,
    problem         text         not null comment '工单问题',
    computer_number int          not null comment '电脑序号',
    class_id        int          not null comment '所属教室ID',
    building_id     int          not null comment '所属实训楼ID',
    status          int          not null comment '状态',
    submit_time     datetime     not null comment '提交时间',
    images_path     varchar(255) null comment '故障图片上传',
    admin_id        int          null comment '接手管理员ID',
    user_name       varchar(50)  not null comment '报修人名称',
    user_phone      char(11)     not null comment '报修人电话',
    user_email      varchar(100) not null comment '报修人邮箱',
    constraint orders_ibfk_1
        foreign key (building_id) references building (building_id),
    constraint orders_ibfk_2
        foreign key (class_id) references class (class_id)
);

create index admin_building_id_FROM_building_building_id
    on orders (building_id);

create index admin_class_id_FROM_classes_class_id
    on orders (class_id);

create table role
(
    role_id   int         not null comment '角色主键'
        primary key,
    role_name varchar(50) not null comment '角色名称'
);

create table administrator
(
    admin_id       int auto_increment comment '管理员ID'
        primary key,
    admin_password varchar(50)  not null comment '管理员密码',
    admin_name     varchar(50)  not null comment '管理员姓名',
    admin_phone    char(11)     not null comment '管理员电话',
    role_id        int          not null comment '管理员权限',
    admin_email    varchar(255) not null comment '管理员邮箱',
    constraint administrator_ibfk_1
        foreign key (role_id) references role (role_id)
);

create index admin_permission_FROM_role_id
    on administrator (role_id);

create table complete_order
(
    order_id        int          not null comment '完成工单ID'
        primary key,
    problem         text         not null comment '工单问题',
    remark          text         not null comment '记录',
    admin_id        int          not null comment '管理员ID',
    complete_time   datetime     not null comment '完成时间',
    image_path      varchar(255) null comment '故障图片',
    class_id        int          not null,
    building_id     int          not null,
    computer_number int          not null,
    constraint complete_order_ibfk_1
        foreign key (admin_id) references administrator (admin_id),
    constraint complete_order_ibfk_2
        foreign key (building_id) references building (building_id),
    constraint complete_order_ibfk_3
        foreign key (class_id) references class (class_id)
);

create index complete_orders_admin_id_FROM_admin_admin_id
    on complete_order (admin_id);

create index complete_orders_building_id_FROM_building_building_id
    on complete_order (building_id);

create index complete_orders_class_id_FROM_class_class_id
    on complete_order (class_id);
