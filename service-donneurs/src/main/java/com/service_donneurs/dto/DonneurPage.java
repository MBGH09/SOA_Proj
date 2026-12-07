package com.service_donneurs.dto;

import java.util.List;

/** One page of the donor list with the total matching count. */
public record DonneurPage(List<DonneurResponse> content, long total) {
}
