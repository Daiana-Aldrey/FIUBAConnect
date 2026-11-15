package ar.edu.uba.fiuba.connect.activity.api;

import java.util.List;

public record ActivityPageResponse<T>(
        List<T> items,
        int page,
        int size,
        int totalElements,
        int totalPages
) {}
