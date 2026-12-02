package com.vms.controller;

import com.vms.dto.DashboardResponse;
import com.vms.dto.ExpiryItemResponse;
import com.vms.entity.ExpiryStatus;
import com.vms.service.DashboardService;
import com.vms.service.ExpiryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only fleet-wide views: the dashboard and the expiry list. */
@RestController
@RequestMapping("/api/v1")
public class FleetOverviewController {

    private final DashboardService dashboard;
    private final ExpiryService expiries;

    public FleetOverviewController(DashboardService dashboard, ExpiryService expiries) {
        this.dashboard = dashboard;
        this.expiries = expiries;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard() {
        return dashboard.summary();
    }

    @GetMapping("/expiries")
    public List<ExpiryItemResponse> expiries(@RequestParam(required = false) Integer days,
            @RequestParam(required = false) ExpiryStatus status) {
        return expiries.list(days, status);
    }
}
