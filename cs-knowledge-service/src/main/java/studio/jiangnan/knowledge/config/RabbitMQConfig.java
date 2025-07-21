package studio.jiangnan.knowledge.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    // 1. 定义交换机名称
    public static final String KNOWLEDGE_EXCHANGE = "knowledge.exchange";

    // 2. 定义队列名称
    public static final String KNOWLEDGE_QUEUE = "knowledge.queue";

    // 3. 定义路由键 (Routing Key)
    public static final String KNOWLEDGE_ROUTING_KEY = "knowledge.file.process";

    // 声明一个持久化的Topic类型的交换机
    @Bean
    public TopicExchange knowledgeExchange() {
        return new TopicExchange(KNOWLEDGE_EXCHANGE, true, false);
    }

    // 声明一个持久化的队列
    @Bean
    public Queue knowledgeQueue() {
        return new Queue(KNOWLEDGE_QUEUE, true);
    }

    // 将队列绑定到交换机，并指定路由键
    @Bean
    public Binding knowledgeBinding() {
        return BindingBuilder
                .bind(knowledgeQueue())
                .to(knowledgeExchange())
                .with(KNOWLEDGE_ROUTING_KEY);
    }

    /**
     * 声明一个使用Jackson 2进行JSON序列化的MessageConverter。
     * 当这个Bean存在时，Spring Boot AMQP会自动使用它来替换默认的SimpleMessageConverter。
     *
     * @return Jackson2JsonMessageConverter实例
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    /**
     * 自定义 RabbitTemplate Bean。
     * Spring Boot在检测到我们自定义了RabbitTemplate后，会使用我们这个版本，
     * 而不是它自己默认的版本。
     *
     * @param connectionFactory Spring Boot自动注入的连接工厂
     * @param messageConverter  自动注入上面定义的jsonMessageConverter
     * @return 配置好的RabbitTemplate实例
     */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
        RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        // 【关键】为RabbitTemplate显式地设置我们自定义的JSON消息转换器
        rabbitTemplate.setMessageConverter(messageConverter);
        return rabbitTemplate;
    }
}