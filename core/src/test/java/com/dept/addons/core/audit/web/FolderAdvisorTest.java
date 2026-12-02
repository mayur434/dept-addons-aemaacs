package com.dept.addons.core.audit.web;

import static com.dept.addons.core.audit.web.ApiFixture.json;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import org.apache.sling.api.resource.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(AemContextExtension.class)
class FolderAdvisorTest {

    private final AemContext context = new AemContext();
    private ApiFixture api;

    @BeforeEach
    void repository() throws PersistenceException {
        api = new ApiFixture(context);
        page("/content/brand-a/en/home", "English", "brand-a/components/page");
        page("/content/marketing", "Marketing", "brand-b/components/page");
        context.create().resource("/content/experience-fragments/brand-a/header");
        context.create().resource("/content/dam/brand-a");
        context.create().resource("/content/empty");
        context.resourceResolver().delete(context.resourceResolver().getResource("/content/brand-b"));
        context.resourceResolver().commit();
        api.start("true");
    }

    private void page(String path, String title, String type) {
        Map<String, Object> page = new LinkedHashMap<String, Object>();
        page.put("jcr:primaryType", "cq:Page");
        context.create().resource(path, page);
        Map<String, Object> content = new LinkedHashMap<String, Object>();
        content.put("jcr:title", title);
        content.put("sling:resourceType", type);
        context.create().resource(path + "/jcr:content", content);
    }

    private JsonObject validate(String... contentRoots) {
        return json(api.call("POST", "validate", "focus", "component-usage", "project", "brand-a", "contentRoot", contentRoots));
    }

    private static JsonObject folder(JsonObject body, String path) {
        for (JsonElement one : body.getAsJsonArray("folders")) {
            if (path.equals(one.getAsJsonObject().get("path").getAsString())) {
                return one.getAsJsonObject();
            }
        }
        throw new AssertionError(path + " not in " + body);
    }

    private static List<String> suggested(JsonObject folder) {
        List<String> paths = new ArrayList<String>();
        for (JsonElement one : folder.getAsJsonArray("suggestions")) {
            paths.add(one.getAsJsonObject().get("path").getAsString());
        }
        return paths;
    }

    @Test
    void aGoodFolderIsNamedByItsTitle() {
        JsonObject body = validate("/content/brand-a/en/home");
        assertEquals("ok", folder(body, "/content/brand-a/en/home").get("state").getAsString());
        assertEquals("Found: English", folder(body, "/content/brand-a/en/home").get("message").getAsString());
        assertTrue(body.get("canStart").getAsBoolean(), body.toString());
    }

    @Test
    void aMissingFolderGetsTheClosestExistingOnes() {
        JsonObject body = validate("/content/brand-aa/en");
        JsonObject folder = folder(body, "/content/brand-aa/en");
        assertEquals("error", folder.get("state").getAsString());
        assertEquals("/content/brand-aa/en does not exist, or you may not read it.", folder.get("message").getAsString());
        assertEquals("/content/brand-a/en", suggested(folder).get(0), body.toString());
        JsonObject issue = body.getAsJsonArray("issues").get(0).getAsJsonObject();
        assertEquals("/content/brand-aa/en", issue.get("path").getAsString());
        assertEquals(1, body.getAsJsonArray("issues").size(), body.toString());
    }

    @Test
    void wrongPlacesAreSaidWithAWayOut() {
        JsonObject body = validate("/content/dam/brand-a", "/content/experience-fragments/brand-a", "content/brand-a/");
        assertEquals(FolderAdvisor.DAM, folder(body, "/content/dam/brand-a").get("message").getAsString());
        assertTrue(suggested(folder(body, "/content/dam/brand-a")).contains("/content/brand-a"), body.toString());
        JsonObject fragments = folder(body, "/content/experience-fragments/brand-a");
        assertTrue(fragments.get("message").getAsString().contains("Experience Fragment folder"));
        assertEquals("experienceFragmentRoots",
                fragments.getAsJsonArray("suggestions").get(0).getAsJsonObject().get("field").getAsString());
        assertEquals("/content/brand-a", suggested(folder(body, "content/brand-a/")).get(0), body.toString());
        assertEquals(3, body.getAsJsonArray("issues").size(), body.toString());
    }

    @Test
    void overlapIsAnErrorAndAFolderWithoutPagesOnlyAHint() {
        JsonObject body = validate("/content/brand-a", "/content/brand-a/en");
        assertEquals("/content/brand-a/en is already inside /content/brand-a.",
                folder(body, "/content/brand-a/en").get("message").getAsString());
        JsonObject empty = validate("/content/empty");
        assertEquals("warning", folder(empty, "/content/empty").get("state").getAsString());
        assertTrue(empty.get("valid").getAsBoolean(), empty.toString());
    }

    @Test
    void aFolderOfAnotherProjectIsPointedOut() {
        JsonObject body = validate("/content/marketing");
        assertEquals("warning", folder(body, "/content/marketing").get("state").getAsString());
        assertTrue(folder(body, "/content/marketing").get("message").getAsString().contains("brand-b"), body.toString());
    }

    @Test
    void aProjectWithoutItsOwnFolderIsToldWhereItMayLive() {
        JsonObject body = json(api.call("POST", "validate", "focus", "component-usage", "project", "brand-b"));
        JsonArray missing = body.getAsJsonArray("missing");
        // once for the site folder, once for the fragment folder
        assertEquals(2, missing.size(), body.toString());
        assertEquals("experienceFragmentRoots", missing.get(1).getAsJsonObject().get("field").getAsString());
        assertEquals("brand-b", missing.get(0).getAsJsonObject().get("project").getAsString());
        assertEquals("/content/marketing", suggested(missing.get(0).getAsJsonObject()).get(0), body.toString());
    }

    @Test
    void startRefusesWithTheSameWordsAndPaths() {
        com.google.gson.JsonObject refused = json(api.call("POST", "start", "focus", "component-usage", "project", "brand-a",
                "contentRoot", "/content/gone"));
        assertEquals(validate("/content/gone").getAsJsonArray("issues"), refused.getAsJsonArray("issues"));
    }

    @Test
    void similarNamesAreRecognised() {
        assertTrue(FolderAdvisor.similarity("brand-aa", "brand-a") > 0.8);
        assertTrue(FolderAdvisor.similarity("fixture", "dept-audit-fixture") > 0.6);
        assertTrue(FolderAdvisor.similarity("marketing", "brand-a") < 0.5);
        assertEquals("/content/a/b", FolderAdvisor.tidy(" content//a/ b/ "));
    }

    private JsonObject skipped(String name, String... folders) {
        return json(api.call("POST", "validate", "project", "brand-a", "contentRoot", "/content/brand-a", name, folders));
    }

    @Test
    void aFolderToLeaveOutInsideAChosenFolderIsFine() {
        JsonObject body = skipped("leaveOutFolder", "/content/brand-a/en/home");
        assertEquals("ok", folder(body, "/content/brand-a/en/home").get("state").getAsString(), body.toString());
        assertEquals("leaveOutFolders", folder(body, "/content/brand-a/en/home").get("field").getAsString());
        assertTrue(body.get("canStart").getAsBoolean(), body.toString());
    }

    @Test
    void aFolderToLeaveOutOutsideTheChosenOnesOrMissingIsSaidAtItsRow() {
        JsonObject body = skipped("leaveOutFolder", "/content/marketing", "/content/brand-a/en/gone");
        assertEquals("/content/marketing is not inside a chosen folder.", folder(body, "/content/marketing").get("message").getAsString());
        assertEquals("error", folder(body, "/content/brand-a/en/gone").get("state").getAsString());
        assertEquals(false, body.get("canStart").getAsBoolean());
        JsonObject itself = skipped("leaveOutFolder", "/content/brand-a");
        assertTrue(itself.getAsJsonArray("issues").get(0).getAsJsonObject().get("message").getAsString().contains("a chosen folder itself"),
                itself.toString());
        for (JsonElement issue : body.getAsJsonArray("issues")) {
            assertEquals("leaveOutFolders", issue.getAsJsonObject().get("field").getAsString(), body.toString());
            assertTrue(issue.getAsJsonObject().has("path"), body.toString());
        }
    }

    @Test
    void aSampleFolderIsCheckedTheSameWay() {
        JsonObject ok = skipped("sampleFolder", "/content/brand-a/en/home");
        assertEquals("ok", folder(ok, "/content/brand-a/en/home").get("state").getAsString(), ok.toString());
        JsonObject wrong = skipped("sampleFolder", "/content/marketing");
        assertEquals("error", folder(wrong, "/content/marketing").get("state").getAsString());
        assertEquals("sampleFolders", folder(wrong, "/content/marketing").get("field").getAsString());
    }
}
