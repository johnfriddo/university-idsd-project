package it.unict.isd.solar.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The web client is made of static files served by the server itself: they need no token. The tests also check that
 * every file the page and its scripts refer to exists, so a wrong name shows up here rather than as a blank page.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WebClientTest {

    private static final Pattern PAGE_LINKS = Pattern.compile("(?:src|href)=\"([^\"#:]+)\"");
    private static final Pattern MODULE_IMPORTS = Pattern.compile("from '(\\.{1,2}/[^']+)'");

    @Autowired
    private MockMvc mvc;

    @Test
    void theHomePageIsTheClientAndNeedsNoToken() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("<title>Produzione solare</title>")));
    }

    @Test
    void everyFileLinkedByThePageAndImportedByTheScriptsIsServed() throws Exception {
        List<String> links = matches(PAGE_LINKS, new PathMatchingResourcePatternResolver()
                .getResource("classpath:static/index.html").getContentAsString(StandardCharsets.UTF_8));
        assertThat(links).contains("css/app.css", "js/app.js", "webjars/chart.js/dist/chart.umd.min.js");
        for (String link : links) {
            mvc.perform(get("/" + link)).andExpect(status().isOk());
        }

        for (Resource script : new PathMatchingResourcePatternResolver().getResources("classpath:static/js/*.js")) {
            String url = script.getURL().toString();
            URI base = URI.create(url.substring(url.lastIndexOf("/static/") + "/static".length()));
            for (String module : matches(MODULE_IMPORTS, script.getContentAsString(StandardCharsets.UTF_8))) {
                mvc.perform(get(base.resolve(module).toString())).andExpect(status().isOk());
            }
        }
    }

    private static List<String> matches(Pattern pattern, String text) throws IOException {
        List<String> found = new ArrayList<>();
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }
}
