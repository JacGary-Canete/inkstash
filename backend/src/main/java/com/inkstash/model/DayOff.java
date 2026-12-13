package com.inkstash.model;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "days_off",
        uniqueConstraints = @UniqueConstraint(columnNames = {"artist_user_id", "off_date"}))
public class DayOff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "artist_user_id", nullable = false)
    private User artist;

    @Column(name = "off_date", nullable = false)
    private LocalDate date;

    @Column(length = 120)
    private String reason;

    public DayOff() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public User getArtist() { return artist; }
    public void setArtist(User artist) { this.artist = artist; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}