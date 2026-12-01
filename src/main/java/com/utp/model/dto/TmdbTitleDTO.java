package com.utp.model.dto;

import java.io.Serializable;
import java.util.List;

/** A movie or TV title returned by TMDB; it is display-only and never enters commerce. */
public class TmdbTitleDTO implements Serializable {
    private static final long serialVersionUID = 1L;
    private long id;
    private String mediaType;
    private String title;
    private String overview;
    private String posterUrl;
    private String backdropUrl;
    private String year;
    private double voteAverage;
    private double popularity;
    private List<String> genres = List.of();

    public TmdbTitleDTO() { }
    public TmdbTitleDTO(long id, String mediaType, String title, String overview, String posterUrl,
                        String backdropUrl, String year, double voteAverage, double popularity,
                        List<String> genres) {
        this.id=id; this.mediaType=mediaType; this.title=title; this.overview=overview;
        this.posterUrl=posterUrl; this.backdropUrl=backdropUrl; this.year=year;
        this.voteAverage=voteAverage; this.popularity=popularity;
        this.genres=genres == null ? List.of() : List.copyOf(genres);
    }
    public long getId(){return id;} public String getMediaType(){return mediaType;}
    public String getTitle(){return title;} public String getOverview(){return overview;}
    public String getPosterUrl(){return posterUrl;} public String getBackdropUrl(){return backdropUrl;}
    public String getYear(){return year;} public double getVoteAverage(){return voteAverage;}
    public double getPopularity(){return popularity;} public List<String> getGenres(){return genres;}
}