package com.utp.service;

import com.utp.model.dto.TmdbTitleDTO;
import com.utp.model.dto.TmdbGenreDTO;
import com.utp.model.dto.TmdbProviderDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in smoke test against the real TMDB API. It never prints the credential.
 * Run with -Ddatebayo.tmdb.live-test=true after setting the private config property.
 */
@EnabledIfSystemProperty(named = "datebayo.tmdb.live-test", matches = "true")
class TmdbLiveSmokeTest {
    @Test
    void configuredApplicationServiceCanFetchRealPopularMoviesAndImages() throws Exception {
        TmdbService service = new TmdbService();
        assertTrue(service.isConfigured(),
                "AppConfig did not resolve a non-empty TMDB_READ_TOKEN from the effective Java process configuration.");
        List<TmdbTitleDTO> titles = service.discover("movie", "", 1);
        assertFalse(titles.isEmpty(), "TMDB returned no popular movie records.");
        assertTrue(titles.stream().anyMatch(title -> title.getId() > 0 && !title.getTitle().isBlank()),
                "TMDB JSON did not contain a usable title.");
        assertTrue(titles.stream().anyMatch(title -> !title.getPosterUrl().isBlank()),
                "No result included a poster URL from TMDB image configuration.");
    }

    @Test
    void realPeruProvidersGenresAndDiscoverFiltersAreAvailable() throws Exception {
        TmdbService service = new TmdbService();
        assertTrue(service.isConfigured(), "AppConfig did not resolve the private TMDB token.");
        List<TmdbProviderDTO> providers = service.providers();
        List<TmdbGenreDTO> genres = service.genres("movie");
        assertFalse(providers.isEmpty(), "TMDB returned no streaming providers for Peru.");
        assertFalse(genres.isEmpty(), "TMDB returned no movie genres.");
        List<TmdbTitleDTO> filtered = service.discover("movie", "", 1, "",
                genres.get(0).getSelection(), "", 0);
        assertFalse(filtered.isEmpty(), "The official genre-filtered movie endpoint returned no results.");
        assertTrue(filtered.stream().allMatch(title -> title.getMediaType().equals("movie")));
    }
}
