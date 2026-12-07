package com.service_donneurs.dto;

import com.service_donneurs.model.DecisionDon;

public record EntretienRequest(

        String tension,

        Double hemoglobine,

        DecisionDon decision

) {
}