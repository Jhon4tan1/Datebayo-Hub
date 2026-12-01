package com.utp.model.dto;

import java.io.Serializable;

/** Official TMDB genre option for a specific media type. */
public class TmdbGenreDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private String id;
    private String name;
    private String mediaType;

    public TmdbGenreDTO() { }
    public TmdbGenreDTO(String id, String name, String mediaType) {
        this.id = id;
        this.name = name;
        this.mediaType = mediaType;
    }
    public String getId() { return id; }
    public String getName() { return name; }
    public String getMediaType() { return mediaType; }
    public String getSelection() { return mediaType + ":" + id; }
}
