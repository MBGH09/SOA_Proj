package com.service_donneurs.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "donneurs.identity")
public class DonorIdentityProperties {

    private String demoDonorSubject;

    private Long demoDonorId;

    public String getDemoDonorSubject() {
        return demoDonorSubject;
    }

    public void setDemoDonorSubject(String demoDonorSubject) {
        this.demoDonorSubject = demoDonorSubject;
    }

    public Long getDemoDonorId() {
        return demoDonorId;
    }

    public void setDemoDonorId(Long demoDonorId) {
        this.demoDonorId = demoDonorId;
    }
}
