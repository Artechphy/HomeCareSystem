-- M1 PostgreSQL 16 课程演示种子。
-- 数据来自 frontend/shell/src/mock/seedData.ts 的 INITIAL_MOCK_DB。
-- 先执行 01_schema.sql，在空的 M1 表中按依赖顺序一次性导入。

BEGIN;

-- 三角色账号，显示名和联系方式均保留样张原值。
INSERT INTO m1_user (user_id, role, name, phone, status) VALUES
    ('U-ELDER-01', 'ELDER', '张建国', '138-0010-2041', 'ACTIVE'),
    ('U-ELDER-02', 'ELDER', '陈淑芬', '139-0010-5582', 'ACTIVE'),
    ('U-WORKER-01', 'WORKER', '李桂兰', '136-1122-3001', 'ACTIVE'),
    ('U-WORKER-02', 'WORKER', '赵强', '136-1122-3002', 'ACTIVE'),
    ('U-WORKER-03', 'WORKER', '孙梅', '136-1122-3003', 'ACTIVE'),
    ('U-ADMIN-01', 'ADMIN', '王明', '135-0000-0001', 'ACTIVE');

-- 老人和劳务人员档案。角色列取各表约定默认值。
INSERT INTO m1_elder_profile (user_id, age, address, emergency_note) VALUES
    ('U-ELDER-01', 74, '海淀区学院路翠微南里 3号楼 2单元 401', '仅工作日白天接受上门；周二下午为个人休息时间'),
    ('U-ELDER-02', 79, '海淀区知春里小区 7号楼 1单元 202', '对清洁剂气味敏感，请使用温和无香洗涤剂');

INSERT INTO m1_worker_profile (user_id, rating, completed_orders, available_summary) VALUES
    ('U-WORKER-01', 4.9, 128, '周一至周六 08:30-18:00 可接单（已签张建国周一/三/五早间合同）'),
    ('U-WORKER-02', 4.7, 64, '每天 09:00-19:00 可接单（擅长深度保洁与代购协助）'),
    ('U-WORKER-03', 4.8, 92, '周一至周五 10:00-18:30 可接单（擅长适老清淡烹饪）');

-- 五项服务项目，包含完整描述和参考单价。
INSERT INTO m1_service_item (service_id, category, name, default_duration_min, hourly_rate, is_active, description) VALUES
    ('SVC-01', '保洁整理', '居家日常保洁', 120, 45, TRUE, '客厅、卧室、厨卫表面除尘与地面湿拖，轻拿轻放不打乱老人原有物品摆放。'),
    ('SVC-02', '衣物洗护', '衣物清洗与晾晒收纳', 60, 40, TRUE, '分类机洗/手洗日常衣物与床品，完成晾晒、折叠及归位。'),
    ('SVC-03', '居家做饭', '营养家常餐制作', 90, 50, TRUE, '按老人饮食禁忌（少油少盐软烂）现场制作一餐两菜一汤并清理灶台。'),
    ('SVC-04', '日常协助', '生鲜代购与整理入库', 60, 35, TRUE, '按清单就近采买蔬菜粮油，核对小票并按保质期分类放入冰箱。'),
    ('SVC-05', '保洁整理', '厨房油烟机与灶台深度清理', 120, 60, TRUE, '针对重油污区域做低刺激表面清洁，保持通风安全。');

-- 将 Mock 的 skills 数组逐项拆为关联记录。
INSERT INTO m1_worker_skill (worker_id, service_id) VALUES
    ('U-WORKER-01', 'SVC-01'),
    ('U-WORKER-01', 'SVC-02'),
    ('U-WORKER-01', 'SVC-03'),
    ('U-WORKER-02', 'SVC-01'),
    ('U-WORKER-02', 'SVC-04'),
    ('U-WORKER-02', 'SVC-05'),
    ('U-WORKER-03', 'SVC-02'),
    ('U-WORKER-03', 'SVC-03'),
    ('U-WORKER-03', 'SVC-04');

-- 六个账号的统一演示密码为 HomeCare@2026，仅供课程演示与联调。
INSERT INTO sys_user_credential (user_id, password_hash) VALUES
    ('U-ELDER-01', '$2b$12$O5I5ngMx4ixHteK6EVYsDOmcYVIipXwJZJXcDCxEJtmBGxsE6jsBy'),
    ('U-ELDER-02', '$2b$12$CWBU605WpMKcrrDlMrouSOlJ5885H1cpoGErEg8T/lcLrhumb901K'),
    ('U-WORKER-01', '$2b$12$R0oPG/pcD5RS7DuJ.9cT1uE31u8ZMVE41d/VR7uU8M4ZxGwKrVW8i'),
    ('U-WORKER-02', '$2b$12$PR8BqoIx6OEEzjghPEQpRegQWKqX77ByCPAIOBYZEnLfLGWyNTADq'),
    ('U-WORKER-03', '$2b$12$rVJqV08h5x3ytdSG4pVu6.xM29aValclr3n2MM7IoaUJfgnJfPUOC'),
    ('U-ADMIN-01', '$2b$12$AehUFVkp7xk2320LVKWYv.YGvfo/LHzPq.0fLFqBdBIQJSI5Y2Ap.');

COMMIT;
