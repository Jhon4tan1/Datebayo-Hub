package com.utp.model.dto;

import java.io.Serializable;
import java.util.List;

/** Enriched title details plus the provider response for Peru. */
public class TmdbDetailsDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private TmdbTitleDTO title;
    private Integer runtime;
    private List<String> genres = List.of();
    private List<TmdbProviderDTO> providers = List.of();
    private boolean availabilityKnown;
    private String providerLink;
    public TmdbDetailsDTO() { }
    public TmdbDetailsDTO(TmdbTitleDTO title, Integer runtime, List<String> genres,
                          List<TmdbProviderDTO> providers, boolean availabilityKnown, String providerLink) {
        this.title=title; this.runtime=runtime; this.genres=genres == null ? List.of() : List.copyOf(genres);
        this.providers=providers == null ? List.of() : List.copyOf(providers);
        this.availabilityKnown=availabilityKnown; this.providerLink=providerLink;
    }
    public TmdbTitleDTO getTitle(){return title;} public Integer getRuntime(){return runtime;}
    public List<String> getGenres(){return genres;} public List<TmdbProviderDTO> getProviders(){return providers;}
    public boolean isAvailabilityKnown(){return availabilityKnown;} public String getProviderLink(){return providerLink;}
}