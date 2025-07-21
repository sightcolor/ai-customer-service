// cs-common/src/.../common/config/CommonAutoConfiguration.java
package studio.jiangnan.common.config;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@ComponentScan("studio.jiangnan.common") // 扫描 common 包下的所有组件
public class CommonAutoConfiguration {
}