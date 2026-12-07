package com.rooted.rooted_backend.music;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class MusicTrackCatalogSeeder implements ApplicationRunner {

    private static final Pattern FILE_NAME = Pattern.compile("^([a-z0-9_]+)(?:-(\\d+))?\\.mp3$",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> INSTRUMENT_SLUGS = List.of(
            "yal", "kinnaram", "panchamuga_vaathiyam", "tutari", "parai", "thudi", "nedunthaarai");

    private final MusicTrackRepository trackRepository;
    private final ResourceLoader resourceLoader;
    private final Map<Integer, Integer> soundPricesPaise;
    private final Map<String, Integer> trackPriceOverridesPaise;

    public MusicTrackCatalogSeeder(MusicTrackRepository trackRepository, ResourceLoader resourceLoader,
            @Value("${rooted.music.sound-prices-paise:1=9900,2=14900,3=20000}") String prices,
            @Value("${rooted.music.track-prices-paise:yal-1=9900,yal-2=14900,yal-3=20000}") String overrides) {
        this.trackRepository = trackRepository;
        this.resourceLoader = resourceLoader;
        this.soundPricesPaise = parsePrices(prices);
        this.trackPriceOverridesPaise = parseTrackPriceOverrides(overrides);
    }

    @Override
    public void run(ApplicationArguments args) {
        int discovered = 0;
        Set<String> discoveredTracks = new HashSet<>();
        for (String slug : INSTRUMENT_SLUGS) {
            for (int soundNumber = 1; soundNumber <= 20; soundNumber++) {
                final int currentSoundNumber = soundNumber;
                String filename = slug + (soundNumber == 1 ? "" : "-" + soundNumber) + ".mp3";
                Resource resource = resourceLoader.getResource("classpath:/private-music/" + filename);
                if (!resource.exists()) continue;
                if (!FILE_NAME.matcher(filename).matches()) continue;

                Integer price = trackPriceOverridesPaise.getOrDefault(slug + "-" + currentSoundNumber,
                        soundPricesPaise.get(currentSoundNumber));
                boolean active = price != null && price > 0;
                String title = displayTitle(slug)
                        + (currentSoundNumber == 1 ? "" : " — Sound " + currentSoundNumber);

                MusicTrack track = trackRepository.findByInstrumentSlugAndSoundNumber(slug, currentSoundNumber)
                        .orElseGet(() -> new MusicTrack(slug, currentSoundNumber, title, filename, price, active));
                track.update(title, price, active);
                trackRepository.save(track);
                discoveredTracks.add(slug + "-" + currentSoundNumber);
                discovered++;
            }
        }
        if (discovered == 0) {
            throw new IllegalStateException("No private music files are packaged under private-music/.");
        }

        trackRepository.findAll().stream()
                .filter(track -> INSTRUMENT_SLUGS.contains(track.getInstrumentSlug()))
                .filter(track -> !discoveredTracks.contains(
                        track.getInstrumentSlug() + "-" + track.getSoundNumber()))
                .filter(MusicTrack::isActive)
                .forEach(track -> {
                    track.deactivate();
                    trackRepository.save(track);
                });
    }

    private Map<Integer, Integer> parsePrices(String value) {
        Map<Integer, Integer> prices = new HashMap<>();
        for (String entry : value.split(",")) {
            String[] parts = entry.trim().split("=", 2);
            if (parts.length != 2) continue;
            try {
                int soundNumber = Integer.parseInt(parts[0].trim());
                int pricePaise = Integer.parseInt(parts[1].trim());
                if (soundNumber > 0 && pricePaise > 0) prices.put(soundNumber, pricePaise);
            } catch (NumberFormatException ignored) {
                // Ignore malformed optional price entries; those tracks stay unavailable for purchase.
            }
        }
        return prices;
    }

    private Map<String, Integer> parseTrackPriceOverrides(String value) {
        Map<String, Integer> prices = new HashMap<>();
        for (String entry : value.split(",")) {
            String[] parts = entry.trim().split("=", 2);
            if (parts.length != 2 || !parts[0].matches("[a-z0-9_]+-[1-9][0-9]*")) continue;
            try {
                int pricePaise = Integer.parseInt(parts[1].trim());
                if (pricePaise > 0) prices.put(parts[0], pricePaise);
            } catch (NumberFormatException ignored) {
                // Ignore malformed optional overrides; the sound-number price remains available.
            }
        }
        return prices;
    }

    private String displayTitle(String slug) {
        return switch (slug) {
            case "yal" -> "Yāl";
            case "kinnaram" -> "Kinnaram";
            case "panchamuga_vaathiyam" -> "Panchamuga Vaathiyam";
            case "nedunthaarai" -> "Nedunthaarai";
            default -> StringUtils.capitalize(slug.replace('_', ' '));
        };
    }
}
