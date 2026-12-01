package com.utp.model.dto;

import java.io.Serializable;

/** Streaming provider returned for the requested country by TMDB/JustWatch. */
public class TmdbProviderDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private String name;
    private String logoUrl;
    private String category;
    private String id;
    public TmdbProviderDTO() { }
    public TmdbProviderDTO(String id, String name, String logoUrl, String category) {
        this.id=id; this.name=name; this.logoUrl=logoUrl; this.category=category;
    }
    public String getId(){return id;} public String getName(){return name;} public String getLogoUrl(){return logoUrl;}
    public String getCategory(){return category;}
}
