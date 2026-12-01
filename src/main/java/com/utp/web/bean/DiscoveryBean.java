package com.utp.web.bean;

import com.utp.model.dto.TmdbDetailsDTO;
import com.utp.model.dto.TmdbGenreDTO;
import com.utp.model.dto.TmdbProviderDTO;
import com.utp.model.dto.TmdbTitleDTO;
import com.utp.service.ApiException;
import com.utp.service.TmdbService;
import jakarta.annotation.PostConstruct;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.io.Serializable;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSF view controller for the academic, display-only TMDB discovery module. */
@Named
@ViewScoped
public class DiscoveryBean implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final Map<ApiException.Kind,String> ERRORS = Map.of(
            ApiException.Kind.NO_CONNECTION,"discovery.error.connection",
            ApiException.Kind.TIMEOUT,"discovery.error.timeout",
            ApiException.Kind.NOT_FOUND,"discovery.error.notFound",
            ApiException.Kind.INVALID_INPUT,"discovery.error.badRequest",
            ApiException.Kind.UNAUTHORIZED,"discovery.error.unauthorized",
            ApiException.Kind.RATE_LIMIT,"discovery.error.rateLimit",
            ApiException.Kind.SERVER_ERROR,"discovery.error.server",
            ApiException.Kind.BAD_RESPONSE,"discovery.error.response");
    @Inject private TmdbService tmdbService;
    private String filter = "all";
    private String query;
    private String providerId = "";
    private String genreSelection = "";
    private String year = "";
    private String minRating = "0";
    private int page = 1;
    private List<TmdbTitleDTO> titles = List.of();
    private List<TmdbProviderDTO> providers = List.of();
    private List<TmdbGenreDTO> genres = List.of();
    private TmdbDetailsDTO details;
    private String errorKey;
    private String providerErrorKey;
    private String genreErrorKey;

    @PostConstruct public void init() {
        if (tmdbService.isConfigured()) {
            try { providers = tmdbService.providers(); }
            catch (ApiException e) { providerErrorKey = ERRORS.getOrDefault(e.getKind(), "discovery.error.response"); }
            loadGenres();
        }
        load();
    }
    public void search() { page=1; details=null; load(); }
    public void applyFilters() { page=1; details=null; load(); }
    public void closeDetails() { details = null; }
    public void resetFilters() {
        filter = "all"; query = ""; providerId = ""; genreSelection = "";
        year = ""; minRating = "0"; page = 1; details = null;
        loadGenres();
        load();
    }
    public void selectFilter(String value) {
        filter = List.of("all","movie","tv","anime").contains(value) ? value : "all";
        if (("movie".equals(filter) && genreSelection.startsWith("tv:"))
                || (("tv".equals(filter) || "anime".equals(filter)) && genreSelection.startsWith("movie:"))) {
            genreSelection = "";
        }
        loadGenres();
        page=1; details=null; load();
    }
    public void selectProvider(String value) {
        String candidate = value == null ? "" : value;
        providerId = providers.stream().anyMatch(p -> p.getId().equals(candidate)) ? candidate : "";
        page = 1; details = null; load();
    }
    public void nextPage() { if (page < 500) page++; details=null; load(); }
    public void previousPage() { if (page > 1) page--; details=null; load(); }
    public void open(TmdbTitleDTO title) {
        errorKey=null; details=null;
        try { details=tmdbService.details(title); }
        catch (ApiException e) { errorKey=ERRORS.getOrDefault(e.getKind(),"discovery.error.response"); }
    }
    private void load() {
        titles=List.of(); errorKey=null;
        if (!tmdbService.isConfigured()) return;
        try { titles=tmdbService.discover(filter,query,page,providerId,genreSelection,year,parseRating()); }
        catch (ApiException e) { errorKey=ERRORS.getOrDefault(e.getKind(),"discovery.error.response"); }
    }
    private void loadGenres() {
        genreErrorKey = null;
        if (!tmdbService.isConfigured()) { genres = List.of(); return; }
        try { genres = tmdbService.genres(filter); }
        catch (ApiException e) {
            genres = List.of();
            genreErrorKey = ERRORS.getOrDefault(e.getKind(), "discovery.error.response");
        }
    }
    private double parseRating() {
        try { return Double.parseDouble(minRating); }
        catch (NumberFormatException ignored) { return 0; }
    }
    public boolean isFeatureEnabled(){return tmdbService.isFeatureEnabled();}
    public boolean isConfigured(){return tmdbService.isConfigured();}
    public String getFilter(){return filter;} public String getQuery(){return query;}
    public void setQuery(String query){this.query=query;}
    public String getProviderId(){return providerId;}
    public void setProviderId(String value){
        String candidate = value == null ? "" : value;
        providerId = candidate.isBlank() || providers.stream().anyMatch(p -> p.getId().equals(candidate)) ? candidate : "";
    }
    public String getGenreSelection(){return genreSelection;}
    public void setGenreSelection(String value){
        String candidate = value == null ? "" : value;
        genreSelection = candidate.isBlank() || genres.stream().anyMatch(g -> g.getSelection().equals(candidate)) ? candidate : "";
    }
    public String getYear(){return year;}
    public void setYear(String value){year = value != null && value.matches("(?:18|19|20|21)\\d{2}") ? value : "";}
    public String getMinRating(){return minRating;}
    public void setMinRating(String value){minRating = List.of("0","5","6","7","8","9").contains(value) ? value : "0";}
    public List<TmdbProviderDTO> getProviders(){return providers;}
    public List<TmdbGenreDTO> getGenres(){return genres;}
    public Map<String,String> getYearOptions(){
        Map<String,String> options = new LinkedHashMap<>();
        for (int y = Year.now().getValue(); y >= 1950; y--) options.put(String.valueOf(y), String.valueOf(y));
        return options;
    }
    public int getPage(){return page;} public List<TmdbTitleDTO> getTitles(){return titles;}
    public TmdbDetailsDTO getDetails(){return details;}
    public String getErrorKey(){
        if (errorKey != null) return errorKey;
        if (providerErrorKey != null) return providerErrorKey;
        return genreErrorKey;
    }
    public boolean isSearchError(){return errorKey != null;}
}
