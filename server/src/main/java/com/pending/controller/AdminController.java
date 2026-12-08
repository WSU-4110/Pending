package com.pending.controller;

import com.pending.dto.AdminDashboardResponse;
import com.pending.dto.AdminLoginRequest;
import com.pending.dto.AdminLoginResponse;
import com.pending.dto.AdminUserResponse;
import com.pending.service.AdminService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/login")
    public ResponseEntity<AdminLoginResponse> login(@Valid @RequestBody AdminLoginRequest request) {
        return ResponseEntity.ok(adminService.login(request));
    }

    @GetMapping("/dashboard")
    public ResponseEntity<AdminDashboardResponse> getDashboard() {
        return ResponseEntity.ok(adminService.getDashboardStats());
    }

    @GetMapping("/users/search")
    public ResponseEntity<AdminUserResponse> searchUserByEmail(@RequestParam("email") String email) {
        return ResponseEntity.ok(adminService.findUserByEmail(email));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<AdminUserResponse> softDeleteUser(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.softDeleteUser(id));
    }

    @PostMapping("/users/{id}/reactivate")
    public ResponseEntity<AdminUserResponse> reactivateUser(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.reactivateUser(id));
    }
}
