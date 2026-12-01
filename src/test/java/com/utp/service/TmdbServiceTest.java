package com.utp.service;

import com.sun.net.httpserver.HttpServer;
import com.utp.model.dto.TmdbDetailsDTO;
import com.utp.model.dto.TmdbGenreDTO;
import com.utp.model.dto.TmdbProviderDTO;
import com.utp.model.dto.TmdbTitleDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the REST adapter against a local JSON fixture server; never accesses TMDB or PostgreSQL. */
class TmdbServiceTest {
    private HttpServer server;
    private TmdbService service;
    private AtomicReference<String> authorization;
    private List<String> requests;

    @BeforeEach void start() throws Exception {
        authorization = new AtomicReference<>();
        requests = new CopyOnWriteArrayList<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/3/", exchange -> {
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            String path = exchange.getRequestURI().getPath();
            requests.add(exchange.getRequestURI().toString());
            String body;
            if (path.endsWith("/configuration")) {
                body = "{\"images\":{\"secure_base_url\":\"https://image.tmdb.org/t/p/\",\"poster_sizes\":[\"w342\",\"w500\"],\"backdrop_sizes\":[\"w780\"],\"logo_sizes\":[\"w92\"]}}";
            } else if (path.endsWith("/watch/providers/movie") || path.endsWith("/watch/providers/tv")) {
                body = "{\"results\":[{\"provider_id\":337,\"provider_name\":\"Disney Plus\",\"logo_path\":\"/d.png\"},{\"provider_id\":789,\"provider_name\":\"ViX\",\"logo_path\":\"/v.png\"},{\"provider_id\":901,\"provider_name\":\"Extra Provider\",\"logo_path\":\"/e.png\"},{\"provider_id\":9,\"provider_name\":\"Amazon Prime Video\",\"logo_path\":\"/p.png\"},{\"provider_id\":8,\"provider_name\":\"Netflix\",\"logo_path\":\"/n.png\"},{\"provider_id\":384,\"provider_name\":\"HBO Max\",\"logo_path\":\"/m.png\"},{\"provider_id\":283,\"provider_name\":\"Crunchyroll\",\"logo_path\":\"/c.png\"}]}";
            } else if (path.endsWith("/genre/movie/list")) {
                body = "{\"genres\":[{\"id\":18,\"name\":\"Drama\"}]}";
            } else if (path.endsWith("/genre/tv/list")) {
                body = "{\"genres\":[{\"id\":18,\"name\":\"Drama\"}]}";
            } else if (path.endsWith("/search/multi")) {
                String decodedQuery = URLDecoder.decode(exchange.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
                if (decodedQuery.contains("query=no-results")) {
                    body = "{\"page\":1,\"total_pages\":1,\"results\":[]}";
                } else {
                    body = "{\"page\":1,\"total_pages\":1,\"results\":["
                            + "{\"id\":9,\"media_type\":\"person\",\"name\":\"Excluded person\"},"
                            + "{\"id\":41,\"media_type\":\"movie\",\"title\":\"Pelicula\",\"overview\":\"Sinopsis\",\"poster_path\":\"/p.jpg\",\"backdrop_path\":\"/b.jpg\",\"release_date\":\"2025-01-01\",\"vote_average\":8.4,\"popularity\":50},"
                            + "{\"id\":42,\"media_type\":\"tv\",\"name\":\"Serie\",\"first_air_date\":\"2024-04-01\",\"vote_average\":7.6,\"popularity\":20}]}";
                }
            } else if (path.endsWith("/movie/41")) {
                body = "{\"id\":41,\"title\":\"Pelicula\",\"overview\":\"Sinopsis\",\"poster_path\":\"/p.jpg\",\"backdrop_path\":\"/b.jpg\",\"release_date\":\"2025-01-01\",\"vote_average\":8.4,\"runtime\":120,\"genres\":[{\"id\":18,\"name\":\"Drama\"}]}";
            } else if (path.endsWith("/movie/41/watch/providers")) {
                body = "{\"results\":{\"PE\":{\"link\":\"https://www.themoviedb.org/movie/41/watch\",\"flatrate\":[{\"provider_id\":8,\"provider_name\":\"Netflix\",\"logo_path\":\"/n.png\"}]},\"US\":{\"flatrate\":[{\"provider_id\":99,\"provider_name\":\"Wrong region\"}]}}}";
            } else {
                body = "{\"results\":[]}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(responseStatus.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        service = new TmdbService(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/3/"),
                "fixture-only-token", true, HttpClient.newHttpClient(), 3);
    }

    @AfterEach void stop() { if (server != null) server.stop(0); }

    @Test void emptySearchResponseReturnsNoTitlesForTheFaceletsEmptyState() throws Exception {
        assertTrue(service.discover("all", "no-results", 1).isEmpty());
    }

    @Test void rateLimitIsTranslatedWithoutLeakingTheCredential() {
        responseStatus.set(429);
        ApiException error = assertThrows(ApiException.class, () -> service.discover("movie", "title", 1));
        assertEquals(ApiException.Kind.RATE_LIMIT, error.getKind());
        assertFalse(error.getMessage().contains("fixture-only-token"));
    }
    @Test void bearerJsonSearchExcludesPeopleAndBuildsOfficialPosterUrl() throws Exception {
        List<TmdbTitleDTO> titles = service.discover("all", "pelicula", 1);
        assertEquals(2, titles.size());
        assertTrue(titles.stream().noneMatch(t -> t.getTitle().contains("person")));
        assertEquals("movie", titles.get(0).getMediaType());
        assertTrue(titles.get(0).getPosterUrl().startsWith("https://image.tmdb.org/t/p/w500/"));
        assertEquals("Bearer fixture-only-token", authorization.get());
    }

    @Test void detailUsesOnlyPeruProviderDataAndIncludesGenres() throws Exception {
        TmdbTitleDTO selected = new TmdbTitleDTO(41,"movie","Pelicula","","","","2025",8.4,0,List.of());
        TmdbDetailsDTO details = service.details(selected);
        assertEquals(120, details.getRuntime());
        assertEquals(List.of("Drama"), details.getGenres());
        assertTrue(details.isAvailabilityKnown());
        assertEquals(1, details.getProviders().size());
        assertEquals("Netflix", details.getProviders().get(0).getName());
        assertTrue(details.getProviderLink().contains("themoviedb.org"));
    }

    @Test void missingTokenDoesNotSendRequest() {
        TmdbService unconfigured = new TmdbService(URI.create("http://127.0.0.1/3/"), "", true, HttpClient.newHttpClient(), 1);
        assertThrows(ApiException.class, () -> unconfigured.discover("movie", "", 1));
    }

    @Test void officialDiscoverFiltersAreSentToTmdb() throws Exception {
        service.discover("movie", "", 2, "8", "movie:18", "2024", 7);
        String request = requests.stream().filter(value -> value.startsWith("/3/discover/movie?")).findFirst().orElseThrow();
        String decoded = URLDecoder.decode(request, StandardCharsets.UTF_8);
        assertTrue(decoded.contains("with_watch_providers=8"));
        assertTrue(decoded.contains("watch_region=PE"));
        assertTrue(decoded.contains("with_genres=18"));
        assertTrue(decoded.contains("primary_release_year=2024"));
        assertTrue(decoded.contains("vote_average.gte=7.0"));
        assertTrue(decoded.contains("sort_by=popularity.desc"));
    }

    @Test void providerAndGenreChoicesComeFromTmdbResponses() throws Exception {
        List<TmdbProviderDTO> providers = service.providers();
        assertEquals(List.of("Netflix", "Amazon Prime Video", "Disney Plus", "HBO Max", "Crunchyroll", "ViX", "Extra Provider"),
                providers.stream().map(TmdbProviderDTO::getName).toList());
        assertEquals("8", providers.get(0).getId());
        assertTrue(providers.get(0).getLogoUrl().endsWith("/w92/n.png"));
        List<TmdbGenreDTO> genres = service.genres("movie");
        assertEquals(1, genres.size());
        assertEquals("movie:18", genres.get(0).getSelection());
        assertTrue(requests.stream().anyMatch(value -> value.startsWith("/3/watch/providers/movie?watch_region=PE")));
    }

    @Test void providerFilterOnTextSearchUsesPeruTitleAvailability() throws Exception {
        List<TmdbTitleDTO> titles = service.discover("all", "pelicula", 1, "8", "", "", 0);
        assertEquals(1, titles.size());
        assertEquals("Pelicula", titles.get(0).getTitle());
        assertTrue(requests.contains("/3/movie/41/watch/providers"));
    }
}
