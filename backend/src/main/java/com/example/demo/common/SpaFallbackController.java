package com.example.demo.common;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * SPA 路由回退（仅单 jar 部署需要：前端 build 产物打进 resources/static）。
 * 前端用 history 路由（/login、/register、/dashboard），浏览器刷新这些路径时
 * 后端没有对应控制器，这里兜底转发到 index.html，由 Vue Router 接管渲染。
 *
 * 为什么正则只匹配"单段且不含点"的路径：
 * - /api/** 是多段路径，永远不会被这里捕获，API 404 保持正常 JSON 行为；
 * - 带点的路径（/assets/xxx.js 等静态资源）也不匹配，避免吞掉真实文件。
 */
@Controller
public class SpaFallbackController {

    @RequestMapping(value = "/{path:[^\\.]*}")
    public String forward() {
        return "forward:/index.html";
    }
}
