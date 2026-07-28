package com.artgallery.dto;

import jakarta.validation.constraints.*;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public class ListingForm {
    @NotBlank(message = "Title is required")
    @Size(max = 255, message = "Title must be under 255 characters")
    private String title;
    @NotBlank(message = "Image URL is required")
    private String imageUrl;
    @NotBlank(message = "Category is required")
    private String category;
    @NotBlank(message = "Description is required")
    private String description;
    @NotNull(message = "Starting bid is required")
    @DecimalMin(value = "0.01", message = "Starting bid must be greater than 0")
    private Double startingBid;
    @NotNull(message = "Bid increment is required")
    @DecimalMin(value = "0.01", message = "Bid increment must be greater than 0")
    private Double bidIncrement;
    @DecimalMin(value = "0.01", message = "Reserve price must be greater than 0")
    private Double reservePrice;
    @NotNull(message = "Start date is required")
    @FutureOrPresent(message = "Start date cannot be in the past")
    private LocalDate startDate;
    @NotNull(message = "Duration is required")
    @Min(value = 1, message = "Duration must be at least 1 day")
    @Max(value = 30, message = "Duration cannot exceed 30 days")
    private Integer durationDays;
    @NotBlank(message = "Artist name is required")
    private String artistName;

    private String technique;
    @Min(value = 1000, message = "Year made must be a valid year")
    @Max(value = 2026, message = "Year made cannot be in the future")
    private Integer yearMade;

    private String sizeDimension;
    private String orientation;

    public String getArtistName() { return artistName; }
    public void setArtistName(String artistName) { this.artistName = artistName; }

    public String getTechnique() { return technique; }
    public void setTechnique(String technique) { this.technique = technique; }

    public Integer getYearMade() { return yearMade; }
    public void setYearMade(Integer yearMade) { this.yearMade = yearMade; }

    public String getSizeDimension() { return sizeDimension; }
    public void setSizeDimension(String sizeDimension) { this.sizeDimension = sizeDimension; }

    public String getOrientation() { return orientation; }
    public void setOrientation(String orientation) { this.orientation = orientation; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public Double getStartingBid() { return startingBid; }
    public void setStartingBid(Double startingBid) { this.startingBid = startingBid; }

    public Double getBidIncrement() { return bidIncrement; }
    public void setBidIncrement(Double bidIncrement) { this.bidIncrement = bidIncrement; }

    public Double getReservePrice() { return reservePrice; }
    public void setReservePrice(Double reservePrice) { this.reservePrice = reservePrice; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public Integer getDurationDays() { return durationDays; }
    public void setDurationDays(Integer durationDays) { this.durationDays = durationDays; }
}