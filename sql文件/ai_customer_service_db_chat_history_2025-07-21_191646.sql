-- MySQL dump 10.13  Distrib 8.4.4, for Win64 (x86_64)
--
-- Host: 127.0.0.1    Database: ai_customer_service_db
-- ------------------------------------------------------
-- Server version	8.4.4

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `chat_history`
--

DROP TABLE IF EXISTS `chat_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `chat_history` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID，自增',
  `user_id` bigint NOT NULL COMMENT '关联的用户ID',
  `session_id` varchar(64) COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '会话ID，用于标识一次完整的连续对话',
  `prompt` text COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '用户的提问内容',
  `response` mediumtext COLLATE utf8mb4_unicode_ci COMMENT 'AI模型的回答内容',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录创建时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '记录更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_id_session_id` (`user_id`,`session_id`) COMMENT '用于快速检索特定用户的会话历史',
  CONSTRAINT `fk_chat_history_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=14 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='聊天历史记录表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `chat_history`
--

/*!40000 ALTER TABLE `chat_history` DISABLE KEYS */;
INSERT INTO `chat_history` VALUES (1,2,'b69e6182-0d4e-4f3c-8952-123547257698','你好，你能为我做什么？','你好！我可以为你做很多事情，取决于你的需求。例如，我可以：\n\n* **回答你的问题：**  你可以问我各种各样的问题，从事实性的问题到更开放式、富有创造性的问题。  我尽力提供准确和有用的信息。\n\n* **生成文本：** 我可以写故事、诗歌、文章、代码、电子邮件等等。  你可以提供主题或关键词，我将尽力满足你的要求。\n\n* **翻译语言：** 我可以将文本翻译成多种语言。\n\n* **总结文本：** 我可以概括长篇文章或文档的主要内容。\n\n* **提供创意建议：**  如果你需要一些灵感，我可以提供一些想法。\n\n* **扮演不同的角色：** 例如，我可以扮演一位导师、作家或历史人物。\n\n\n请告诉我你今天想让我做什么？  越具体越好，这样我才能更好地帮助你。\n','2025-07-21 18:38:41','2025-07-21 18:38:45'),(2,2,'b69e6182-0d4e-4f3c-8952-123547257698','你的模型是什么','我是一个大型语言模型，由 Google 训练。','2025-07-21 18:38:59','2025-07-21 18:39:06'),(3,2,'f48371eb-65bc-459e-9123-2104110f868b','你好，写一段100字作用的小故事','老街拐角的修鞋匠，一辈子只修鞋。他有着一双粗糙却灵巧的手，能将破损的皮革缝补得天衣无缝。一个雨夜，一位衣衫褴褛的老人，捧着一双沾满泥泞的旧鞋，颤巍巍地走到他面前。修鞋匠没问价钱，默默地接过来，认真地修补着。老人走了，只留下几枚硬币，和一句哽咽的感谢。第二天清晨，修鞋匠发现，那几枚硬币下压着一张泛黄的照片，照片里，是他年轻时，穿着那双旧鞋子的模样。\n','2025-07-21 18:39:31','2025-07-21 18:39:33'),(5,2,'f48371eb-65bc-459e-9123-2104110f868b','续写故事','CANCELED OR NO RESPONSE','2025-07-21 18:46:17','2025-07-21 18:46:18'),(6,2,'02c95693-07e5-43f9-bf80-5909a2ba5ea7',' 如何申请调休','要申请调休，请按照以下步骤操作：\n\n1. 在HR系统的“考勤管理”模块中登录。\n2. 点击左侧的“请假申请”按钮。\n3. 在弹出的“请假申请表单”页面中，填写相关信息。具体包括：\n   - 提交日期：请在表格中填写具体的提交日期（例如：“2022-08-15”）。\n   - 请假事由：请在表格中填写具体的请假事由（例如：“因工作需要加班”）。\n   - 调休请求人信息：请在表格中填写具体的调休假请求人信息（例如：“申请人姓名：XXX，性别：XXXX，证件类型及号码：XXXX，联系电话：XXXX，邮箱地址：XXXX”）。\n\n4. 点击下方的“提交申请”按钮。\n5. 在弹出的确认框中，核对所有输入的信息无误后点击“确定”按钮完成请假申请。\n\n请注意，以上信息可能因系统版本、操作环境等因素有所不同。因此，在实际应用中，请根据您的具体需求和情况进行相应的调整和优化。','2025-07-21 18:56:26','2025-07-21 18:56:48'),(7,7,'28e63d20-4b51-4fb7-bd26-ac7a4125f8f4','1','1 is the smallest natural number, the smallest positive integer, and the multiplicative identity.  It\'s also the first odd number.  Is there anything specific you\'d like to know about the number 1?\n','2025-07-21 19:04:07','2025-07-21 19:04:09'),(8,7,'57bdc326-5e8c-4a71-8e08-0bb82fbba09a','123','123 is a three-digit integer.  Is there anything specific you\'d like to know about it?\n','2025-07-21 19:04:19','2025-07-21 19:04:20'),(9,2,'dabc30d5-cd20-4586-8e82-688fc2dd6fc0','如何申请公司培训？','要申请公司培训，您可以按照以下步骤操作：\n\n1. **登录公司HR系统**：\n   - 如果您在公司内部使用HRA（人力资源管理系统）系统来管理员工福利和培训活动，那么登录系统通常会包括用户名和密码。请根据公司的具体操作流程和信息输入规范进行登录。\n\n2. **检查并确认您的申请权限**：\n   - 登录成功后，通常需要在“员工信息”页面中查看并确认您是否具有相应的培训申请权限。\n   - 如果您未被确认为有培训申请权限，那么请务必按照公司提供的培训申请流程进行操作，例如：提交完整的培训申请表、提供有效的身份证明文件等。\n   - 同时，如果您发现申请的培训活动或福利政策与公司的实际情况存在显著差异的情况，请务必及时向公司的HR部门报告并提出相关问题和建议，以便公司的HR部门及时对存在的问题进行分析处理，并根据需要及时调整公司的培训申请流程、优化福利政策等方面的相关管理措施和操作策略，以确保公司能够按照既定的培训申请流程和福利政策进行全面有效的运营和发展，从而不断提升公司的整体竞争力。\n\n3. **提交完整的培训申请表**：\n   - 一旦您确认了有培训申请权限的情况，并且也已经按照公司的培训申请流程和福利政策全面、完整地完成了相关的操作准备工作和信息输入工作，那么接下来就需要在“员工信息”页面中选择并点击“培训申请管理”模块中的“提交完整的培训申请表”按钮，以完成对所申请的培训活动或福利政策的相关审核申请确认工作，并按照公司的相关培训申请流程和福利政策进行全面、完整地完成了相关的操作准备工作和信息输入工作。\n\n4. **提供有效的身份证明文件**：\n   - 一旦您确认了有培训申请权限的情况，并且也已经按照公司的培训申请流程和福利政策全面、完整地完成了相关的操作准备工作和信息输入工作，那么接下来就需要在“员工信息”页面中选择并点击“培训申请管理”模块中的“提交完整的培训申请表”按钮，以完成对所申请的培训活动或福利政策的相关审核申请确认工作，并按照公司的相关培训申请流程和福利政策进行全面、完整地完成了相关的操作准备工作和信息输入工作。\n\n5. **查看并确认审核结果**：\n   - 一旦您确认了有培训申请权限的情况，并且也已经按照公司的培训申请流程和福利政策全面、完整地完成了相关的操作准备工作和信息输入工作，那么接下来就需要在“员工信息”页面中选择并点击“培训申请管理”模块中的“查看审核结果”按钮，以完成对所申请的培训活动或福利政策的相关审核申请确认工作，并按照公司的相关培训申请流程和福利政策进行全面、完整地完成了相关的操作准备工作和信息输入工作。','2025-07-21 19:06:14','2025-07-21 19:06:54'),(12,2,'0b52d00f-ebfb-401e-91a8-9768c1542d1b','员工子女教育补贴如何申请？','员工子女教育补贴申请的流程可能会因地区和公司政策的不同而有所差异。\n\n1. **登录员工管理系统**：\n   员工可以通过HR系统或指定的申请渠道登录系统。这通常涉及到输入用户名和密码，然后通过验证身份的方式进入系统。\n\n2. **查看员工子女教育补贴申请信息页面**：\n   在登录系统并查看员工基本信息后，员工可以在“员工子女教育补贴申请信息”页面中查看相关申请信息，包括但不限于：\n\n- **补贴名称及金额**：该栏通常显示补贴的名称及其对应的补贴金额。\n\n- **补贴起止日期（以年为单位）》：该栏通常显示补贴的起止日期，例如从2019年到2020年连续两年享受此补贴。\n\n- **补贴申请方式（通过HR系统提交、指定的其他途径提交等）》：该栏通常显示补贴申请的方式，例如直接通过HR系统提交、指定的其他途径提交等。\n\n- **补贴办理进度查询方法**（如在“补贴申请信息”页面中点击“补贴办cheng进度查询方法”链接获取）**》：\n\n- **补贴申请进度查询方法一：在员工子女教育补贴申请信息页面中点击“补贴办cheng进度查询方法一”链接，您将被弹出一个网页窗口，在此网页窗口中，您可以输入所需要查询的补贴申请进度信息，例如输入“2021年补贴申请进度查询方法-一”的值为“2021年补贴申请进度查询方法-一”。然后点击“确定”按钮完成查询进度信息填写操作。\n\n- **补贴申请进度查询方法二：在员工子女教育补贴申请信息页面中点击“补贴办cheng进度查询方法二”链接，您将被弹出一个网页窗口，在此网页窗口中，您可以输入所需要查询的补贴申请进度信息，例如输入“2021年补贴申请进度查询方法-二”的值为“2021年补贴申请进度查询方法-二”。然后点击“确定”按钮完成查询进度信息填写操作。\n\n- **补贴申请进度查询方法三：在员工子女教育补贴申请信息页面中点击“补贴办cheng进度查询方法三”链接，您将被弹出一个网页窗口，在此网页窗口中，您可以输入所需要查询的补贴申请进度信息，例如输入“2021年补贴申请进度查询方法-三”的值为“2021年补贴申请进度查询方法-三”。然后点击“确定”按钮完成查询进度信息填写操作。\n\n- **补贴申请进度查询方法四：在员工子女教育补贴申请信息页面中点击“补贴办cheng进度查询方法四”链接，您将被弹出一个网页窗口，在此网页窗口中，您可以输入所需要查询的补贴申请进度信息，例如输入“2021年补贴申请进度查询方法-四”的值为“2021年补贴申请进度查询方法-四”。然后点击“确定”按钮完成查询进度信息填写操作','2025-07-21 19:11:20','2025-07-21 19:11:56');
/*!40000 ALTER TABLE `chat_history` ENABLE KEYS */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2025-07-21 19:16:52
