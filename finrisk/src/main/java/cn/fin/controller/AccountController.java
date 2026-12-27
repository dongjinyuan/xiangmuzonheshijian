package cn.fin.controller;

import cn.fin.service.ClaimService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** 账户中心。token 代表当前会话，data 是输入字段，op 是服务器支持的操作名。 */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {
    private final ClaimService service;

    public AccountController(ClaimService service) { this.service = service; }

    @ExceptionHandler(IllegalArgumentException.class)
    Map<String,String> error(IllegalArgumentException ex) { return Map.of("error",ex.getMessage()); }

    @ExceptionHandler(DuplicateKeyException.class)
    Map<String,String> conflict() { return Map.of("error","登录名、部门或待审申请已存在，请刷新后核对"); }

    @GetMapping("/departments")
    Object departments() { return service.accounts.departments(false); }

    @PostMapping("/register")
    Object register(@RequestBody Map<String,String> data) {
        validate(data);
        return service.accounts.register(data);
    }

    @GetMapping("/center")
    Object center(@RequestHeader("X-Session") String token) {
        synchronized (service) {
            var me = service.actor(token,false);
            var accounts = service.accounts;
            return Map.of("profile",me,"departments",accounts.departments(true),
                    "people",me.staff() ? List.of() : accounts.directory(me),
                    "requests",accounts.requests(me));
        }
    }

    @PostMapping("/{op}")
    Object change(@RequestHeader("X-Session") String token, @PathVariable String op,
                  @RequestBody Map<String,String> data) {
        validate(data);
        synchronized (service) {
            var me = service.actor(token,false);
            service.accounts.change(me,op,data);
            if (op.equals("password")) service.cache.logout(token);
            return Map.of("ok",true);
        }
    }

    private void validate(Map<String,String> data) {
        if (data.size()>20 || data.values().stream().anyMatch(v -> v==null || v.length()>200))
            throw new IllegalArgumentException("档案输入为空或超过长度限制");
    }
}
