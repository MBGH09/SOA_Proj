package com.service_donneurs.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.Optional;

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

    public Optional<Long> resolveDonorId(String userId) {
        if (userId == null) {
            return Optional.empty();
        }

        try {
            Long donorId = Long.valueOf(userId);
            if (userId.equals(String.valueOf(donorId))) {
                return Optional.of(donorId);
            }
        } catch (NumberFormatException ignored) {
            // Non-numeric subjects may use the configured demo mapping.
        }

        return userId.equals(demoDonorSubject) && demoDonorId != null
                ? Optional.of(demoDonorId)
                : Optional.empty();
    }

    public boolean matchesDonor(String userId, Long donorId) {
        return userId != null
                && donorId != null
                && (userId.equals(String.valueOf(donorId))
                        || (userId.equals(demoDonorSubject)
                                && demoDonorId != null
                                && demoDonorId.equals(donorId)));
    }
}
