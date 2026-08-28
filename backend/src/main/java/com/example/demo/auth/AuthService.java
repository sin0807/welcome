package com.example.demo.auth;

import com.example.demo.common.BusinessException;
import com.example.demo.moderation.ModerationResult;
import com.example.demo.moderation.ModerationService;
import com.example.demo.user.ModerationStatus;
import com.example.demo.user.Role;
import com.example.demo.user.User;
import com.example.demo.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final ModerationService moderationService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       JwtService jwtService, ModerationService moderationService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.moderationService = moderationService;
    }

    @Transactional
    public AuthResponse register(String username, String password) {
        String name = username == null ? "" : username.trim();

        // 1) 查重先于 LLM 调用：已存在的用户名不必再花一次 LLM 调用/费用
        if (userRepository.existsByUsernameIgnoreCase(name)) {
            throw new BusinessException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "用户名已被占用");
        }

        // 2) LLM 违规判断。FLAG 时拒绝并返回原因；LLM 任何异常都会在 ModerationService
        //    内部降级为"放行 + PENDING_REVIEW"，注册流程不会因为外部 LLM 挂掉而瘫痪
        //   （fail-open 的选择理由写在 ModerationServiceImpl 类注释里）。
        ModerationResult moderation = moderationService.check(name);
        ModerationStatus status = switch (moderation.decision()) {
            case FLAG -> throw new BusinessException(HttpStatus.BAD_REQUEST, "USERNAME_FLAGGED", moderation.reason());
            case DEGRADED_ALLOW -> ModerationStatus.PENDING_REVIEW;
            default -> ModerationStatus.CLEAR;
        };

        // 3) 角色后端写死 USER：绝不接收前端传角色，杜绝"自选 VIP"绕过资源 B 权限
        User user = User.create(name, passwordEncoder.encode(password), Role.USER, status);
        userRepository.save(user);

        // 注册即登录（直接签发 token）：演示流程最短，注册完立刻能测资源 A/B。
        return new AuthResponse(
                jwtService.generateToken(user.getId(), user.getUsername(), user.getRole().name()),
                toUserDto(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(String username, String password) {
        String name = username == null ? "" : username.trim();
        User user = userRepository.findByUsernameIgnoreCase(name).orElse(null);
        // 用户不存在与密码错误返回同一提示：避免通过响应差异做用户名枚举
        if (user == null || !passwordEncoder.matches(password == null ? "" : password, user.getPasswordHash())) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "用户名或密码错误");
        }
        return new AuthResponse(
                jwtService.generateToken(user.getId(), user.getUsername(), user.getRole().name()),
                toUserDto(user));
    }

    private UserDto toUserDto(User u) {
        return new UserDto(u.getUsername(), u.getRole().name(), u.getModerationStatus().name());
    }
}
