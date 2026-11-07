package ar.edu.uba.fiuba.connect.groups.domain;

public record OwnedPublication(long id, String subject, String commission, int year, int semester,
                               int memberCount, int capacity, String proposal, String availability, boolean mine) {}
