package com.example.demo.config;

import com.example.demo.user.ModerationStatus;
import com.example.demo.user.Role;
import com.example.demo.user.User;
import com.example.demo.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 启动时初始化 VIP 测试账号，让面试官能直接验证"资源B可访问"的对比效果。
 * 账号密码来自环境变量（默认值见 .env.example），明文同步写进 README/DEPLOY——
 * 这是刻意为之的演示账号，不是安全疏漏；生产环境按需删除本类即可。
 */
@Component
public class DemoDataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;

    public DemoDataInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder, AppProperties props) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
    }

    @Override
    public void run(String... args) {
        String username = props.demo().vipUsername();
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            return;
        }
        User vip = User.create(username, passwordEncoder.encode(props.demo().vipPassword()),
                Role.VIP, ModerationStatus.CLEAR);
        userRepository.save(vip);
        log.info("VIP 测试账号已初始化：{}（密码见 README/DEPLOY.md）", username);
    }
}
