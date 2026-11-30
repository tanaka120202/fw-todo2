package com.example.todoapp2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAttributeSource;
import org.springframework.web.context.WebApplicationContext;

import jakarta.servlet.Filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:user-management;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:user-management-test.sql",
        "TODO_AUTH_INITIAL_USERNAME=administrator",
        "TODO_AUTH_INITIAL_PASSWORD=admin-test-password",
        "TODO_AUTH_INITIAL_ROLE=ADMIN"
})
@ExtendWith(OutputCaptureExtension.class)
class UserManagementTests {
    @TempDir
    static Path attachmentDirectory;

    @DynamicPropertySource
    static void configureAttachments(DynamicPropertyRegistry properties) {
        properties.add("todo.attachments.directory", () -> attachmentDirectory.toString());
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    UserMapper users;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    BCryptPasswordEncoder encoder;

    @Test
    void administratorManagesUsersAndOwnedTodos(CapturedOutput output) throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        var admin = login(mvc, "administrator", "admin-test-password");
        MvcResult list = mvc.perform(get("/admin/users").session(admin)).andExpect(status().isOk()).andReturn();
        String token = csrf(list);
        mvc.perform(post("/admin/users").session(admin)
                .param("username", "member").param("password", "first-password"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/users").session(admin).param("_csrf", token)
                .param("username", "member").param("password", "first-password"))
                .andExpect(redirectedUrl("/admin/users"));
        var member = users.findByUsername("member");
        long memberId = member.getId();
        assertThat(member.getRole()).isEqualTo(UserAccount.Role.USER);
        assertThat(encoder.matches("first-password", member.getPasswordHash())).isTrue();
        mvc.perform(post("/admin/users").session(admin).param("_csrf", token)
                .param("username", "member").param("password", "another-password"))
                .andExpect(flash().attributeExists("error"));
        assertThat(users.findByUsername("member").getPasswordHash()).isEqualTo(member.getPasswordHash());

        var memberSession = login(mvc, "member", "first-password");
        mvc.perform(get("/admin/users").session(memberSession)).andExpect(status().isForbidden());
        var todoPage = mvc.perform(get("/todos").session(memberSession)).andExpect(status().isOk()).andReturn();
        assertThat(todoPage.getResponse().getContentAsString()).doesNotContain("/admin/users");
        mvc.perform(post("/todos").session(memberSession).param("_csrf", csrf(todoPage))
                .param("title", "Member task").param("priority", "1")).andExpect(redirectedUrl("/todos"));
        mvc.perform(get("/todos").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Member task")));
        mvc.perform(post("/todos").session(admin).param("_csrf", token)
                .param("title", "Admin task").param("priority", "1")).andExpect(redirectedUrl("/todos"));
        String credentials = basicAuth("member", "first-password");
        mvc.perform(post("/api/todos").header("Authorization", credentials)
                .contentType("application/json").content("""
                        {"title":"Member API task","category":"デザイン","priority":1}
                        """))
                .andExpect(status().isCreated());
        assertMcpTodoScope(mvc, credentials);
        var csv = mvc.perform(get("/todos/report.csv").session(memberSession))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment;")))
                .andReturn();
        assertThat(csv.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .contains("Member task").doesNotContain("Admin task");
        mvc.perform(get("/todos/report.csv").param("keyword", "API task").session(memberSession))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Member API task")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Member task"))));
        mvc.perform(get("/admin/audit-logs").session(memberSession)).andExpect(status().isForbidden());
        long adminTodoId = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Admin task'", Long.class);
        mvc.perform(get("/api/todos/{id}", adminTodoId).session(memberSession)).andExpect(status().isNotFound());
        mvc.perform(post("/todos/{id}/delete", adminTodoId).session(memberSession).param("_csrf", csrf(todoPage)))
                .andExpect(status().isNotFound()).andExpect(view().name("error"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE id = ?", Integer.class, adminTodoId))
                .isEqualTo(1);
        mvc.perform(get("/admin/users/{id}/edit", memberId).session(admin)).andExpect(status().isOk());

        MockHttpServletRequestBuilder edit = post("/admin/users/{id}/edit", memberId).session(admin)
                .param("_csrf", token).param("role", "ADMIN").param("password", "reset-password");
        mvc.perform(edit).andExpect(redirectedUrl("/admin/users"));
        member = users.findByUsername("member");
        assertThat(member.isEnabled()).isFalse();
        assertThat(member.getRole()).isEqualTo(UserAccount.Role.ADMIN);
        assertThat(encoder.matches("reset-password", member.getPasswordHash())).isTrue();
        mvc.perform(get("/todos").session(memberSession).accept("text/html")).andExpect(status().is3xxRedirection());

        mvc.perform(post("/admin/users/{id}/edit", memberId).session(admin)
                .param("_csrf", token).param("role", "ADMIN").param("enabled", "true"))
                .andExpect(redirectedUrl("/admin/users"));
        mvc.perform(get("/admin/users").session(login(mvc, "member", "reset-password")))
                .andExpect(status().isOk());

        long adminId = users.findByUsername("administrator").getId();
        mvc.perform(post("/admin/users/{id}/delete", adminId).session(admin).param("_csrf", token))
                .andExpect(flash().attributeExists("error"));
        assertThat(users.findById(adminId)).isNotNull();
        mvc.perform(post("/admin/users/{id}/delete", memberId).session(admin).param("_csrf", token))
                .andExpect(redirectedUrl("/admin/users"));
        assertThat(users.findById(memberId)).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE user_id = ?", Integer.class, memberId))
                .isZero();
        assertThat(output.getAll())
                .contains("Service start method=UserManagementService.create(..) arguments=[String=[redacted], String=[redacted]]")
                .contains("Service success method=UserManagementService.create(..) result=void")
                .contains("Service failure method=UserManagementService.create(..) exception=IllegalArgumentException")
                .containsPattern("Service timing method=UserManagementService.create\\(\\.\\.\\) duration_us=\\d+")
                .doesNotContain("first-password", "another-password", "reset-password", member.getPasswordHash());
    }

    @Test
    void singularTodoApiUsesJsonEnvelopeAndConfiguredCors() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        String credentials = basicAuth("administrator", "admin-test-password");
        String origin = "http://localhost:5173";
        mvc.perform(get("/missing-page").header("Authorization", credentials).accept("text/html"))
                .andExpect(status().isNotFound()).andExpect(view().name("error"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("404")));
        mvc.perform(get("/api/missing-endpoint").header("Authorization", credentials).accept("text/html"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.success").value(false));
        mvc.perform(options("/api/todo").header("Origin", origin)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "Authorization, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(options("/api/todo/42").header("Origin", "https://other.example")
                .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));

        String payload = """
                {"title":"REST task","category":"デザイン","priority":1}
                """;
        var created = mvc.perform(post("/api/todo").header("Authorization", credentials).header("Origin", origin)
                .contentType("application/json").content(payload))
                .andExpect(status().isCreated())
                .andExpect(header().string("Access-Control-Allow-Origin", origin))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.data.title").value("REST task")).andReturn();
        String location = Objects.requireNonNull(created.getResponse().getHeader("Location"));
        assertThat(location).startsWith("/api/todo/");
        mvc.perform(get("/api/todo").header("Authorization", credentials))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isArray());
        mvc.perform(get("/api/todos").header("Authorization", credentials))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        mvc.perform(get(location).header("Authorization", credentials))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("REST task"));
        mvc.perform(put(location).header("Authorization", credentials)
                .contentType("application/json").content(payload.replace("REST task", "Updated task")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("Updated task"));
        mvc.perform(post("/api/todo").header("Authorization", credentials).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.data").isArray());
        mvc.perform(post("/api/todo").header("Authorization", credentials).contentType("application/json").content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false)).andExpect(jsonPath("$.data").hasJsonPath());
        mvc.perform(get("/api/todo/invalid").header("Authorization", credentials))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
        mvc.perform(delete(location).header("Authorization", credentials))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        mvc.perform(delete(location).header("Authorization", credentials))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.success").value(false));
        mvc.perform(get(location).header("Authorization", credentials))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.data").hasJsonPath());
    }

    @Test
    void rollsBackTodoAndHistoryButKeepsTheAuditAttempt() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        String credentials = basicAuth("administrator", "admin-test-password");
        String payload = """
                {"title":"Transaction verification","category":"デザイン","priority":1}
                """;

        var attributes = context.getBean(TransactionAttributeSource.class);
        assertThat(attributes.getTransactionAttribute(TodoService.class.getMethod("create", Todo.class),
                TodoService.class).rollbackOn(new IOException())).isTrue();
        assertThat(attributes.getTransactionAttribute(TodoService.class.getMethod("findById", Long.class),
                TodoService.class).isReadOnly()).isTrue();

        long lastAuditId = jdbc.queryForObject("SELECT COALESCE(MAX(id), 0) FROM audit_logs", Long.class);
        int auditsBefore = jdbc.queryForObject("SELECT COUNT(*) FROM todo_audit_log", Integer.class);
        int historiesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM todo_history", Integer.class);
        jdbc.execute("ALTER TABLE todo_history ADD CONSTRAINT reject_create CHECK (operation <> 'CREATE') NOCHECK");
        try {
            mvc.perform(post("/api/todo").header("Authorization", credentials)
                    .contentType("application/json").content(payload))
                    .andExpect(status().isInternalServerError());
        } finally {
            jdbc.execute("ALTER TABLE todo_history DROP CONSTRAINT reject_create");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE title = 'Transaction verification'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_history", Integer.class)).isEqualTo(historiesBefore);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_audit_log", Integer.class)).isEqualTo(auditsBefore + 1);
        assertThat(jdbc.queryForObject("SELECT outcome FROM audit_logs WHERE id > ?", String.class, lastAuditId))
                .isEqualTo("ROLLED_BACK");

        mvc.perform(post("/api/todo").header("Authorization", credentials)
                .contentType("application/json").content(payload)).andExpect(status().isCreated());
        long id = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Transaction verification'", Long.class);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM todo_history h JOIN todo_audit_log a ON a.operation_id = h.operation_id
                WHERE h.todo_id = ? AND h.operation = 'CREATE' AND a.operation = 'CREATE'
                """, Integer.class, id)).isEqualTo(1);

        var admin = login(mvc, "administrator", "admin-test-password");
        var list = mvc.perform(get("/todos").session(admin)).andExpect(status().isOk()).andReturn();
        mvc.perform(post("/todos/delete").session(admin).param("_csrf", csrf(list))
                .param("ids", String.valueOf(id), String.valueOf(id), "999999")).andExpect(redirectedUrl("/todos"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE id = ?", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_history WHERE todo_id = ? AND operation = 'BULK_DELETE'",
                Integer.class, id)).isEqualTo(1);
    }

    @Test
    void managesAttachmentsAndChecksSizeAndOwnership() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        var admin = login(mvc, "administrator", "admin-test-password");
        var todosPage = mvc.perform(get("/todos").session(admin)).andExpect(status().isOk()).andReturn();
        String token = csrf(todosPage);
        mvc.perform(post("/todos").session(admin).param("_csrf", token)
                .param("title", "Attachment verification").param("priority", "1")).andExpect(redirectedUrl("/todos"));
        long id = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Attachment verification'", Long.class);
        String url = "/todos/" + id + "/attachments";
        mvc.perform(get("/todos/{id}/edit", id).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(url)));
        mvc.perform(get(url).session(admin)).andExpect(status().isOk()).andExpect(view().name("attachments"));

        byte[] data = "attachment contents".getBytes(StandardCharsets.UTF_8);
        var file = new MockMultipartFile("file", "folder/資料.txt", "text/plain", data);
        mvc.perform(multipart(url).file(file).session(admin)).andExpect(status().isForbidden());
        mvc.perform(multipart(url).file(file).param("_csrf", token).session(admin)).andExpect(redirectedUrl(url));
        long attachmentId = jdbc.queryForObject("SELECT id FROM todo_attachments WHERE todo_id = ?", Long.class, id);
        String name = jdbc.queryForObject("SELECT storage_name FROM todo_attachments WHERE id = ?", String.class, attachmentId);
        assertThat(java.util.UUID.fromString(name).toString()).isEqualTo(name);
        Path stored = attachmentDirectory.resolve(name);
        assertThat(stored).exists();
        var download = mvc.perform(get(url + "/" + attachmentId).session(admin))
                .andExpect(status().isOk()).andExpect(content().bytes(data)).andReturn();
        assertThat(ContentDisposition.parse(download.getResponse().getHeader("Content-Disposition")).getFilename())
                .isEqualTo("資料.txt");

        var tooLarge = new MockMultipartFile("file", "large.txt", "text/plain", new byte[10 * 1024 * 1024 + 1]);
        mvc.perform(multipart(url).file(tooLarge).param("_csrf", token).session(admin))
                .andExpect(status().is(413));
        mvc.perform(post("/admin/users").session(admin).param("_csrf", token)
                .param("username", "attachment-member").param("password", "attachment-test-password"))
                .andExpect(redirectedUrl("/admin/users"));
        var member = login(mvc, "attachment-member", "attachment-test-password");
        mvc.perform(get(url + "/" + attachmentId).session(member)).andExpect(status().isNotFound());

        mvc.perform(post(url + "/" + attachmentId + "/delete").session(admin).param("_csrf", token))
                .andExpect(redirectedUrl(url));
        assertThat(stored).doesNotExist();
        mvc.perform(get(url + "/" + attachmentId).session(admin)).andExpect(status().isNotFound());

        mvc.perform(multipart(url).file(file).param("_csrf", token).session(admin)).andExpect(redirectedUrl(url));
        String second = jdbc.queryForObject("SELECT storage_name FROM todo_attachments WHERE todo_id = ?", String.class, id);
        mvc.perform(post("/todos/{id}/delete", id).session(admin).param("_csrf", token))
                .andExpect(redirectedUrl("/todos"));
        assertThat(attachmentDirectory.resolve(second)).doesNotExist();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_attachments WHERE todo_id = ?", Integer.class, id))
                .isZero();
    }

    @Test
    void switchesLanguagesForTheSessionAndTranslatesValidation() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("lang=\"ja\"")));
        var loginPage = mvc.perform(get("/login").param("lang", "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("lang=\"en\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Sign in</h1>"))).andReturn();
        var session = (org.springframework.mock.web.MockHttpSession) loginPage.getRequest().getSession(false);
        var loginResult = mvc.perform(post("/login").session(Objects.requireNonNull(session))
                .param("_csrf", csrf(loginPage)).param("username", "administrator")
                .param("password", "admin-test-password")).andExpect(redirectedUrl("/")).andReturn();
        session = (org.springframework.mock.web.MockHttpSession) loginResult.getRequest().getSession(false);
        mvc.perform(get("/todos").session(session))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(">ToDo list</h1>")));
        mvc.perform(get("/calendar").param("year", "2026").param("month", "4").session(session))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(">April 2026</h1>")));
        mvc.perform(get("/admin/users").session(session))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(">User management</h1>")));
        var create = mvc.perform(get("/todos/new").session(session).param("lang", "fr"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("lang=\"en\""))).andReturn();
        mvc.perform(post("/todos/confirm").session(session).param("_csrf", csrf(create)).param("title", ""))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("Enter a task.")));
        mvc.perform(post("/todos/confirm").session(session).param("_csrf", csrf(create))
                .param("title", "Draft").param("category", "デザイン").param("priority", "1"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(">Confirm new ToDo</h1>")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(">Design</span>")));
        mvc.perform(post("/api/todo").session(session).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Check the information you entered."))
                .andExpect(jsonPath("$.data[?(@.field == 'title')].message").value(org.hamcrest.Matchers.hasItem("Enter a task.")));

        mvc.perform(get("/todos").session(session).param("lang", "ja"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString(">一覧</h1>")));
        mvc.perform(post("/api/todo").session(session).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("入力に誤りがあります"))
                .andExpect(jsonPath("$.data[?(@.field == 'title')].message").value(org.hamcrest.Matchers.hasItem("やることを入力してください")));
    }

    @Test
    @Transactional
    void todoControllerRendersStoredDetailsAndValidatesTheEditForm() throws Exception {
        jdbc.update("INSERT INTO todos (title, category, priority, due_date) VALUES (?, ?, ?, ?)",
                "Transactional controller fixture", "デザイン", 1, java.sql.Date.valueOf("2026-05-03"));
        long id = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Transactional controller fixture'", Long.class);
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
        var admin = login(mvc, "administrator", "admin-test-password");

        var edit = mvc.perform(get("/todos/{id}/edit", id).session(admin))
                .andExpect(status().isOk())
                .andExpect(view().name("edit"))
                .andExpect(model().attribute("todo", org.hamcrest.Matchers.hasProperty(
                        "title", org.hamcrest.Matchers.is("Transactional controller fixture"))))
                .andReturn();
        mvc.perform(post("/todos/{id}/confirm", id).session(admin).param("_csrf", csrf(edit))
                .param("title", "").param("category", "デザイン").param("priority", "1"))
                .andExpect(status().isOk()).andExpect(view().name("edit"))
                .andExpect(model().attributeHasFieldErrors("todo", "title"));
        mvc.perform(post("/todos/{id}/confirm", id).session(admin).param("_csrf", csrf(edit))
                .param("title", "Valid draft").param("category", "デザイン").param("priority", "1"))
                .andExpect(status().isOk()).andExpect(view().name("edit-confirm"));
    }

    @AfterTransaction
    void verifiesControllerFixtureWasRolledBack() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE title = 'Transactional controller fixture'",
                Integer.class)).isZero();
    }

    @Test
    @Transactional
    void configuresAndDisablesReminderAddressWithValidation() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        var page = mvc.perform(get("/settings/reminders").session(admin))
                .andExpect(status().isOk()).andExpect(view().name("reminder-settings")).andReturn();
        String token = csrf(page);
        mvc.perform(post("/settings/reminders").session(admin).param("_csrf", token).param("email", "invalid"))
                .andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("settings", "email"));
        mvc.perform(post("/settings/reminders").session(admin).param("_csrf", token).param("email", "owner@example.test"))
                .andExpect(redirectedUrl("/settings/reminders"));
        assertThat(jdbc.queryForObject("SELECT reminder_email FROM users WHERE username = 'administrator'", String.class))
                .isEqualTo("owner@example.test");
        mvc.perform(post("/settings/reminders").session(admin).param("_csrf", token).param("email", ""))
                .andExpect(redirectedUrl("/settings/reminders"));
        assertThat(jdbc.queryForObject("SELECT reminder_email FROM users WHERE username = 'administrator'", String.class))
                .isNull();
    }

    @Test
    void adminCanSearchAuditWithBeforeAndAfterJsonAndActor() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        String credentials = basicAuth("administrator", "admin-test-password");
        var created = mvc.perform(post("/api/todo").header("Authorization", credentials)
                .contentType("application/json").content("""
                        {"title":"Audit before","category":"デザイン","priority":1}
                        """)).andExpect(status().isCreated()).andReturn();
        String location = Objects.requireNonNull(created.getResponse().getHeader("Location"));
        long id = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
        mvc.perform(put(location).header("Authorization", credentials)
                .contentType("application/json").content("""
                        {"title":"Audit after","category":"デザイン","priority":2}
                        """)).andExpect(status().isOk());
        long actorId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'administrator'", Long.class);
        var row = jdbc.queryForMap("""
                SELECT CAST(old_value AS VARCHAR) AS old_value, CAST(new_value AS VARCHAR) AS new_value, outcome, user_id, ip_address
                FROM audit_logs WHERE action = 'UPDATE' AND entity_id = ?
                """, id);
        var json = new tools.jackson.databind.json.JsonMapper();
        assertThat(json.readTree(row.get("OLD_VALUE").toString()).get("title").asText()).isEqualTo("Audit before");
        assertThat(json.readTree(row.get("NEW_VALUE").toString()).get("title").asText()).isEqualTo("Audit after");
        assertThat(row).containsEntry("OUTCOME", "COMMITTED").containsEntry("USER_ID", actorId)
                .containsEntry("IP_ADDRESS", "127.0.0.1");
        mvc.perform(get("/admin/audit-logs").header("Authorization", credentials)
                .param("action", "UPDATE").param("userId", String.valueOf(actorId)).param("entityId", String.valueOf(id)))
                .andExpect(status().isOk()).andExpect(view().name("admin/audit-logs"))
                .andExpect(model().attribute("logs", org.hamcrest.Matchers.hasSize(1)));
        mvc.perform(delete(location).header("Authorization", credentials)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT outcome FROM audit_logs WHERE action = 'DELETE' AND entity_id = ?",
                String.class, id)).isEqualTo("COMMITTED");
    }

    @Test
    void parentDetailsControlsSubtasksAndCascadesDeletion() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        jdbc.update("INSERT INTO todos (title, category, priority) VALUES ('Subtask parent', 'デザイン', 1)");
        jdbc.update("INSERT INTO todos (title, category, priority) VALUES ('Other parent', 'デザイン', 1)");
        long parent = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Subtask parent'", Long.class);
        long other = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Other parent'", Long.class);
        String path = "/todos/" + parent;
        var page = mvc.perform(get(path).session(admin)).andExpect(status().isOk())
                .andExpect(view().name("todo-detail")).andReturn();
        String token = csrf(page);

        mvc.perform(post(path + "/subtasks").session(admin).param("_csrf", token).param("title", " "))
                .andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("form", "title"));
        for (String title : List.of("First child", "Second child")) {
            mvc.perform(post(path + "/subtasks").session(admin).param("_csrf", token).param("title", title))
                    .andExpect(redirectedUrl(path));
        }
        var ids = jdbc.queryForList("SELECT id FROM todos WHERE parent_id = ? ORDER BY id", Long.class, parent);
        assertThat(ids).hasSize(2);
        String first = "/subtasks/" + ids.get(0);
        String second = "/subtasks/" + ids.get(1);
        mvc.perform(post("/todos/" + other + first + "/toggle").session(admin).param("_csrf", token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/todo/" + ids.get(0)).session(admin)).andExpect(status().isNotFound());
        mvc.perform(post(path + first + "/toggle").session(admin).param("_csrf", token)).andExpect(redirectedUrl(path));
        mvc.perform(get(path).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("50%")));
        assertThat(jdbc.queryForObject("SELECT completed FROM todos WHERE id = ?", Boolean.class, parent)).isFalse();
        mvc.perform(post(path + second + "/toggle").session(admin).param("_csrf", token)).andExpect(redirectedUrl(path));
        assertThat(jdbc.queryForObject("SELECT completed FROM todos WHERE id = ?", Boolean.class, parent)).isTrue();
        mvc.perform(put("/api/todo/" + parent).session(admin).contentType("application/json").content("""
                {"title":"Subtask parent","category":"デザイン","priority":1,"completed":false}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.data.completed").value(true));
        mvc.perform(post(path + second + "/toggle").session(admin).param("_csrf", token)).andExpect(redirectedUrl(path));
        assertThat(jdbc.queryForObject("SELECT completed FROM todos WHERE id = ?", Boolean.class, parent)).isFalse();
        mvc.perform(post(path + second + "/delete").session(admin).param("_csrf", token)).andExpect(redirectedUrl(path));
        assertThat(jdbc.queryForObject("SELECT completed FROM todos WHERE id = ?", Boolean.class, parent)).isTrue();

        mvc.perform(post("/admin/users").session(admin).param("_csrf", token)
                .param("username", "subtask-viewer").param("password", "subtask-test-password"))
                .andExpect(redirectedUrl("/admin/users"));
        var member = login(mvc, "subtask-viewer", "subtask-test-password");
        mvc.perform(get(path).session(member)).andExpect(status().isNotFound());

        mvc.perform(delete("/api/todo/" + parent).session(admin)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE parent_id = ?", Integer.class, parent)).isZero();
        mvc.perform(delete("/api/todo/" + other).session(admin)).andExpect(status().isNoContent());
    }

    @Test
    void createsAppliesAndDeletesOnlyOwnedTemplatesAndRollsBackFailedBatches() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        String path = "/todo-templates";
        var page = mvc.perform(get(path + "/new").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"titles[0]\""))).andReturn();
        String token = csrf(page);
        mvc.perform(post(path).session(admin).param("_csrf", token).param("name", "Invalid template")
                .param("titles[0]", " ")).andExpect(status().isOk())
                .andExpect(model().attributeHasFieldErrors("form", "titles[0]"));
        mvc.perform(post(path).session(admin).param("_csrf", token).param("name", "Batch checklist")
                .param("description", "Two items")
                .param("titles[0]", "Template first").param("titles[1]", "Template second, with comma"))
                .andExpect(redirectedUrl(path));
        long id = jdbc.queryForObject("SELECT id FROM todo_templates WHERE name = 'Batch checklist'", Long.class);
        String entry = path + "/" + id;
        mvc.perform(get(path).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Template second, with comma")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(entry + "/apply")));
        mvc.perform(post("/admin/users").session(admin).param("_csrf", token)
                .param("username", "template-other").param("password", "template-test-password"))
                .andExpect(redirectedUrl("/admin/users"));
        var member = login(mvc, "template-other", "template-test-password");
        var memberList = mvc.perform(get(path).session(member)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Batch checklist"))))
                .andReturn();
        mvc.perform(post(entry + "/apply").session(member).param("_csrf", csrf(memberList)).param("category", "デザイン"))
                .andExpect(status().isNotFound());
        mvc.perform(post(entry + "/delete").session(member).param("_csrf", csrf(memberList)))
                .andExpect(status().isNotFound());

        jdbc.execute("ALTER TABLE todos ADD CONSTRAINT reject_template_second CHECK (title <> 'Template second, with comma') NOCHECK");
        try {
            mvc.perform(post(entry + "/apply").session(admin).param("_csrf", token).param("category", "デザイン"))
                    .andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE title = 'Template first'", Integer.class))
                    .isZero();
        } finally {
            jdbc.execute("ALTER TABLE todos DROP CONSTRAINT reject_template_second");
        }
        mvc.perform(post(entry + "/apply").session(admin).param("_csrf", token).param("category", "デザイン"))
                .andExpect(redirectedUrl("/todos"));
        assertThat(jdbc.queryForList("""
                SELECT title FROM todos
                WHERE title IN ('Template first', 'Template second, with comma') AND category = 'デザイン' AND priority = 2
                ORDER BY id
                """, String.class)).containsExactly("Template first", "Template second, with comma");
        mvc.perform(post(entry + "/delete").session(admin).param("_csrf", token)).andExpect(redirectedUrl(path));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_template_items WHERE template_id = ?", Integer.class, id))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE title LIKE 'Template %'", Integer.class))
                .isEqualTo(2);
    }

    @Test
    @Transactional
    void reordersOnlyTheCompleteOwnedListAndRendersItsSavedOrder() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES (?, ?, 'USER')",
                "reorder-member", encoder.encode("reorder-test-password"));
        long owner = jdbc.queryForObject("SELECT id FROM users WHERE username = 'reorder-member'", Long.class);
        jdbc.update("INSERT INTO todos (title, category, priority, user_id) VALUES ('Order Alpha', 'デザイン', 1, ?)", owner);
        jdbc.update("INSERT INTO todos (title, category, priority, user_id) VALUES ('Order Beta', 'デザイン', 1, ?)", owner);
        jdbc.update("INSERT INTO todos (title, category, priority, display_order) VALUES ('Private row', 'デザイン', 1, 9)");
        long alpha = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Order Alpha'", Long.class);
        long beta = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Order Beta'", Long.class);
        long other = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Private row'", Long.class);
        var member = login(mvc, "reorder-member", "reorder-test-password");
        String url = "/api/todo/reorder";
        mvc.perform(put(url).session(member).contentType("application/json")
                .content("{\"ids\":[\"" + beta + "\",\"" + alpha + "\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        mvc.perform(get("/api/todo").session(member).param("order", "manual"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("Order Beta"))
                .andExpect(jsonPath("$.data[1].title").value("Order Alpha"));
        mvc.perform(get("/todos").session(member).param("order", "manual"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-reorder-url=\"/api/todo/reorder\"")));
        mvc.perform(get("/todos").session(member).param("order", "manual").param("keyword", "Alpha"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("data-reorder-url="))));
        mvc.perform(put(url).session(member).contentType("application/json")
                .content("{\"ids\":[" + alpha + "," + other + "]}")).andExpect(status().isConflict());
        mvc.perform(put(url).session(member).contentType("application/json")
                .content("{\"ids\":[" + alpha + "," + alpha + "]}")).andExpect(status().isBadRequest());
        mvc.perform(put(url).session(member).contentType("application/json")
                .content("{\"ids\":[" + alpha + "]}")).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT display_order FROM todos WHERE id = ?", Integer.class, other)).isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT display_order FROM todos WHERE id = ?", Integer.class, beta)).isEqualTo(1);
    }

    private void assertMcpTodoScope(MockMvc mvc, String credentials) throws Exception {
        var initialize = mvc.perform(mcpRequest(credentials).content("""
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{
                  "protocolVersion":"2025-03-26","capabilities":{},
                  "clientInfo":{"name":"test","version":"1"}}}
                """)).andExpect(status().isOk()).andReturn();
        String sessionId = Objects.requireNonNull(initialize.getResponse().getHeader("Mcp-Session-Id"));
        mvc.perform(mcpRequest(credentials).header("Mcp-Session-Id", sessionId).content("""
                {"jsonrpc":"2.0","method":"notifications/initialized"}
                """)).andExpect(status().isAccepted());
        var result = mvc.perform(mcpRequest(credentials).header("Mcp-Session-Id", sessionId).content("""
                {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"list_todos","arguments":{}}}
                """)).andExpect(status().isOk()).andReturn();
        if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andExpect(status().isOk()).andReturn();
        }
        assertThat(result.getResponse().getContentAsString())
                .contains("Member API task").doesNotContain("Admin task");
    }

    private MockHttpServletRequestBuilder mcpRequest(String credentials) {
        return post("/mcp").header("Authorization", credentials)
                .contentType("application/json").accept("application/json", "text/event-stream");
    }

    private String basicAuth(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void duplicatesTasksThroughTheFormAndRollsBackWhenSubtasksFail() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        long owner = users.findByUsername("administrator").getId();
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES (?, ?, 'USER')",
                "duplicate-member", encoder.encode("duplicate-test-password"));
        var member = login(mvc, "duplicate-member", "duplicate-test-password");
        jdbc.update("INSERT INTO todos (title, detail, category, priority, due_date, completed, user_id) VALUES (?, 'Details', 'デザイン', 1, '2026-11-30', TRUE, ?)",
                "複製元", owner);
        long sourceId = jdbc.queryForObject("SELECT id FROM todos WHERE title = '複製元'", Long.class);
        jdbc.update("INSERT INTO todos (parent_id, title, category, priority, completed, user_id) VALUES (?, 'Child', 'デザイン', 1, TRUE, ?)", sourceId, owner);
        var list = mvc.perform(get("/todos").session(admin)).andExpect(status().isOk()).andReturn();
        String token = csrf(list);
        assertThat(list.getResponse().getContentAsString()).contains("/todo/" + sourceId + "/duplicate", "includeSubtasks");
        mvc.perform(post("/todo/{id}/duplicate", sourceId).session(admin)).andExpect(status().isForbidden());
        var memberList = mvc.perform(get("/todos").session(member)).andReturn();
        mvc.perform(post("/todo/{id}/duplicate", sourceId).session(member).param("_csrf", csrf(memberList)))
                .andExpect(status().isNotFound());
        mvc.perform(post("/todo/{id}/duplicate", Long.MAX_VALUE).session(admin).param("_csrf", token))
                .andExpect(status().isNotFound());
        var result = mvc.perform(post("/todo/{id}/duplicate", sourceId).session(admin).param("_csrf", token)
                .param("includeSubtasks", "true")).andExpect(status().is3xxRedirection()).andReturn();
        long copyId = jdbc.queryForObject("SELECT id FROM todos WHERE title = '複製元（コピー）'", Long.class);
        assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/todos/" + copyId);
        var mapper = context.getBean(TodoMapper.class);
        Todo copy = mapper.findById(copyId, owner);
        assertThat(copy.getCompleted()).isFalse();
        assertThat(copy.getDetail()).isEqualTo("Details");
        assertThat(copy.getPriority()).isEqualTo(1);
        assertThat(copy.getDueDate()).isEqualTo(java.time.LocalDate.of(2026, 11, 30));
        assertThat(mapper.findSubtasks(copyId)).singleElement().satisfies(child -> {
            assertThat(child.getTitle()).isEqualTo("Child");
            assertThat(child.getCompleted()).isFalse();
        });
        mvc.perform(get("/todos/{id}", copyId).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("/todo/" + copyId + "/duplicate")));
        mvc.perform(post("/todo/{id}/duplicate", copyId).session(admin).param("_csrf", token))
                .andExpect(status().is3xxRedirection());
        long parentOnlyId = jdbc.queryForObject("SELECT id FROM todos WHERE title = '複製元（コピー）（コピー）'", Long.class);
        assertThat(mapper.findSubtasks(parentOnlyId)).isEmpty();
        assertThat(mapper.findById(sourceId, owner).getCompleted()).isTrue();
        assertThat(mapper.findSubtasks(sourceId).getFirst().getCompleted()).isTrue();

        int count = jdbc.queryForObject("SELECT COUNT(*) FROM todos", Integer.class);
        jdbc.execute("ALTER TABLE todos ADD CONSTRAINT reject_child_copy CHECK (parent_id IS NULL OR parent_id = " + sourceId + " OR parent_id = " + copyId + ")");
        try {
            mvc.perform(post("/todo/{id}/duplicate", sourceId).session(admin).param("_csrf", token)
                    .param("includeSubtasks", "true")).andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos", Integer.class)).isEqualTo(count);
        } finally {
            jdbc.execute("ALTER TABLE todos DROP CONSTRAINT reject_child_copy");
            jdbc.update("DELETE FROM todos WHERE user_id = ?", owner);
            jdbc.update("DELETE FROM users WHERE username = 'duplicate-member'");
        }
    }

    @Test
    @Transactional
    void bulkStatusUpdatesOnlyAccessibleParentsAndTheirSubtasks() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES (?, ?, 'USER')",
                "bulk-status-member", encoder.encode("bulk-status-password"));
        long owner = users.findByUsername("bulk-status-member").getId();
        long adminId = users.findByUsername("administrator").getId();
        jdbc.update("INSERT INTO todos (title, user_id) VALUES ('Bulk first', ?), ('Bulk second', ?), ('Bulk other', ?)",
                owner, owner, adminId);
        long first = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Bulk first'", Long.class);
        long second = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Bulk second'", Long.class);
        long other = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Bulk other'", Long.class);
        jdbc.update("INSERT INTO todos (title, user_id, parent_id) VALUES ('Bulk child', ?, ?)", owner, first);
        var member = login(mvc, "bulk-status-member", "bulk-status-password");
        var page = mvc.perform(get("/todos").session(member)).andExpect(status().isOk()).andReturn();
        String token = csrf(page);
        assertThat(page.getResponse().getContentAsString()).contains("selection-count", "data-bulk-status", "/todos/status");
        mvc.perform(post("/todos/status").session(member).param("completed", "true").param("ids", "" + first))
                .andExpect(status().isForbidden());
        mvc.perform(post("/todos/status").session(member).param("_csrf", token).param("completed", "true"))
                .andExpect(redirectedUrl("/todos")).andExpect(flash().attribute("message", "todo.bulk.select.required"));
        mvc.perform(get("/todos").session(member)).andExpect(status().isOk());
        var changed = mvc.perform(post("/todos/status").session(member).param("_csrf", token).param("completed", "true")
                .param("ids", "" + first, "" + second, "" + other, "" + first, "" + Long.MAX_VALUE))
                .andExpect(redirectedUrl("/todos")).andExpect(flash().attribute("messageCount", 2)).andReturn();
        var mapper = context.getBean(TodoMapper.class);
        assertThat(mapper.findById(first, owner).getCompleted()).isTrue();
        assertThat(mapper.findById(second, owner).getCompleted()).isTrue();
        assertThat(mapper.findById(other, null).getCompleted()).isFalse();
        assertThat(mapper.findSubtasks(first).getFirst().getCompleted()).isTrue();
        mvc.perform(get("/todos").session(member).flashAttrs(changed.getFlashMap()))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("2件のタスクを完了に設定しました。")));
        mvc.perform(post("/todos/status").session(member).param("_csrf", token).param("completed", "false")
                .param("ids", "" + first, "" + second)).andExpect(flash().attribute("messageCount", 2));
        assertThat(mapper.findById(first, owner).getCompleted()).isFalse();
        assertThat(mapper.findSubtasks(first).getFirst().getCompleted()).isFalse();
        mvc.perform(post("/todos/status").session(member).param("_csrf", token).param("completed", "true")
                .param("ids", "" + other)).andExpect(flash().attribute("messageCount", 0));
        var admin = login(mvc, "administrator", "admin-test-password");
        var adminPage = mvc.perform(get("/todos").session(admin)).andReturn();
        mvc.perform(post("/todos/status").session(admin).param("_csrf", csrf(adminPage)).param("completed", "true")
                .param("ids", "" + first, "" + other)).andExpect(flash().attribute("messageCount", 2));
        assertThat(mapper.findById(other, null).getCompleted()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_history WHERE todo_id = ? AND operation = 'BULK_STATUS'",
                Integer.class, first)).isEqualTo(3);
    }

    @Test
    @Transactional
    void tagsSurviveConfirmationAndCanBeSearchedUpdatedAndCleared() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        var create = mvc.perform(get("/todos/new").session(admin)).andExpect(status().isOk()).andReturn();
        String token = csrf(create);
        assertThat(create.getResponse().getContentAsString()).contains("tag-autocomplete.js", "_tagNames", "tag-input");
        mvc.perform(post("/todos/confirm").session(admin).param("_csrf", token)
                .param("title", "Tagged fixture").param("category", "デザイン").param("priority", "2")
                .param("tagNames", "Java", "Progress 10%"))
                .andExpect(view().name("create-confirm"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("name=\"tagNames\" value=\"Java\"")));
        mvc.perform(post("/todos/new").session(admin).param("_csrf", token).param("tagNames", "Java"))
                .andExpect(view().name("create"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("value=\"Java\"")));
        mvc.perform(post("/todos/confirm").session(admin).param("_csrf", token)
                .param("tagNames", "x".repeat(101))).andExpect(view().name("create"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("タグ名は100文字以内")));
        mvc.perform(post("/todos").session(admin).param("_csrf", token)
                .param("title", "Tagged fixture").param("category", "デザイン").param("priority", "2")
                .param("tagNames", "Java", " Java ", "Progress 10%"))
                .andExpect(redirectedUrl("/todos"));
        long id = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Tagged fixture'", Long.class);
        TagMapper tags = context.getBean(TagMapper.class);
        assertThat(tags.findNames(id)).containsExactly("Java", "Progress 10%");
        mvc.perform(get("/api/tags/search")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tags/search").session(admin).param("q", "Jav"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Java"))
                .andExpect(jsonPath("$[0].id").isNumber());
        mvc.perform(get("/api/tags/search").session(admin).param("q", "%"))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Progress 10%"));
        mvc.perform(get("/api/tags/search").session(admin).param("q", ""))
                .andExpect(content().json("[]"));
        mvc.perform(get("/todos/{id}/edit", id).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("value=\"Java\"")));
        mvc.perform(get("/todos/{id}", id).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Java")));
        mvc.perform(post("/todos/{id}/confirm", id).session(admin).param("_csrf", token)
                .param("title", "Tagged fixture").param("category", "デザイン").param("priority", "2")
                .param("completed", "false")
                .param("tagNames", "Java"))
                .andExpect(view().name("edit-confirm"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("value=\"Java\"")));
        mvc.perform(post("/todos/{id}", id).session(admin).param("_csrf", token)
                .param("title", "Tagged fixture").param("category", "デザイン").param("priority", "2")
                .param("completed", "false")
                .param("tagNames", "Java"))
                .andExpect(redirectedUrl("/todos"));
        assertThat(tags.findNames(id)).containsExactly("Java");
        mvc.perform(put("/api/todo/{id}", id).session(admin).contentType("application/json")
                .content("{\"title\":\"Tagged fixture\",\"category\":\"デザイン\",\"priority\":2}"))
                .andExpect(status().isOk());
        assertThat(tags.findNames(id)).containsExactly("Java");
        mvc.perform(post("/todo/{id}/duplicate", id).session(admin).param("_csrf", token))
                .andExpect(status().is3xxRedirection());
        long copyId = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Tagged fixture（コピー）'", Long.class);
        assertThat(tags.findNames(copyId)).containsExactly("Java");
        mvc.perform(post("/todos/{id}", id).session(admin).param("_csrf", token)
                .param("title", "Tagged fixture").param("category", "デザイン").param("priority", "2")
                .param("completed", "false")
                .param("_tagNames", "on"))
                .andExpect(redirectedUrl("/todos"));
        assertThat(tags.findNames(id)).isEmpty();
        mvc.perform(post("/todos/{id}/delete", copyId).session(admin).param("_csrf", token))
                .andExpect(redirectedUrl("/todos"));
        assertThat(tags.findNames(copyId)).isEmpty();
    }

    @Test
    @Transactional
    void quickEntryUsesTheExistingValidatedApiAndChecksCsrf() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        var page = mvc.perform(get("/todos").session(admin)).andExpect(status().isOk()).andReturn();
        String token = csrf(page);
        assertThat(page.getResponse().getContentAsString()).contains("quick-entry", "quick-row-template",
                "todo-quick-entry.js", "csrf-header", "data-category=\"プログラミング\"", "id=\"todo-list\"");
        mvc.perform(get("/todos").session(admin).param("category", "デザイン"))
                .andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("data-category=\"デザイン\"")));
        String json = "{\"title\":\"Quick fixture\",\"category\":\"プログラミング\",\"priority\":2,\"completed\":false}";
        mvc.perform(post("/api/todo").session(admin).contentType("application/json")
                .header("X-Requested-With", "XMLHttpRequest").content(json)).andExpect(status().isForbidden());
        mvc.perform(post("/api/todo").session(admin).contentType("application/json")
                .header("X-Requested-With", "XMLHttpRequest").header("X-CSRF-TOKEN", "invalid").content(json))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/todo").session(admin).contentType("application/json")
                .header("X-Requested-With", "XMLHttpRequest").header("X-CSRF-TOKEN", token).content(json))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.title").value("Quick fixture"))
                .andExpect(jsonPath("$.data.priority").value(2)).andExpect(jsonPath("$.data.completed").value(false));
        mvc.perform(post("/api/todo").session(admin).contentType("application/json")
                .header("X-Requested-With", "XMLHttpRequest").header("X-CSRF-TOKEN", token)
                .content("{\"title\":\" \",\"category\":\"プログラミング\",\"priority\":2}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data[0].field").value("title"));
        mvc.perform(post("/api/todo").session(admin).contentType("application/json")
                .header("X-Requested-With", "XMLHttpRequest").header("X-CSRF-TOKEN", token)
                .content("{\"title\":\"" + "x".repeat(256) + "\",\"category\":\"プログラミング\",\"priority\":2}"))
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE title = 'Quick fixture'", Integer.class)).isEqualTo(1);
    }

    @Test
    void shortcutCatalogAndTaskFormsShareTheKeyboardControls() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        mvc.perform(get("/api/shortcuts")).andExpect(status().isUnauthorized());
        var admin = login(mvc, "administrator", "admin-test-password");
        var page = mvc.perform(get("/todos").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("keyboard-shortcuts.js")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-key=\"Ctrl+N\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<dialog id=\"shortcut-help\""))).andReturn();
        mvc.perform(get("/api/shortcuts").session(admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].key").value("Ctrl+N"))
                .andExpect(jsonPath("$[0].action").value("new"))
                .andExpect(jsonPath("$[0].description").value("新規タスク作成"))
                .andExpect(jsonPath("$[7].key").value("Escape"));
        mvc.perform(get("/todos/new").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-shortcut-save")));
        mvc.perform(post("/todos/confirm").session(admin).param("_csrf", csrf(page))
                .param("title", "Shortcut draft").param("category", "デザイン").param("priority", "2"))
                .andExpect(view().name("create-confirm"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-shortcut-save")));
        mvc.perform(get("/api/shortcuts").session(admin).param("lang", "en"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].description").value("Create a new task"));
    }

    @Test
    @Transactional
    void smartDatesArePreviewedValidatedAndSavedThroughTaskForms() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        mvc.perform(get("/api/date/parse").param("input", "明日")).andExpect(status().isUnauthorized());
        var admin = login(mvc, "administrator", "admin-test-password");
        var today = java.time.LocalDate.now(SmartDateParser.ZONE);
        var tomorrow = today.plusDays(1);
        mvc.perform(get("/api/date/parse").session(admin).param("input", "明日"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.date").value(tomorrow.toString()))
                .andExpect(jsonPath("$.data.baseDate").value(today.toString()));
        mvc.perform(get("/api/date/parse").session(admin).param("input", "2月30日"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false));
        mvc.perform(get("/api/date/parse").session(admin)).andExpect(status().isBadRequest());
        var page = mvc.perform(get("/todos/new").session(admin)).andExpect(status().isOk()).andReturn();
        assertThat(page.getResponse().getContentAsString()).contains("dueDateText", "smart-date.js", "date-preview");
        String token = csrf(page);
        mvc.perform(post("/todos/confirm").session(admin).param("_csrf", token)
                .param("title", "Smart date fixture").param("category", "デザイン").param("priority", "2")
                .param("dueDateText", "明日"))
                .andExpect(view().name("create-confirm"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(tomorrow.toString())));
        mvc.perform(post("/todos/confirm").session(admin).param("_csrf", token)
                .param("title", "Smart date fixture").param("category", "デザイン").param("priority", "2")
                .param("dueDateText", "2月30日"))
                .andExpect(view().name("create")).andExpect(model().attributeHasFieldErrors("todo", "dueDateText"));
        mvc.perform(post("/todos").session(admin).param("_csrf", token)
                .param("title", "Invalid smart date").param("dueDateText", "未定"))
                .andExpect(view().name("create"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE title = 'Invalid smart date'", Integer.class)).isZero();
        mvc.perform(post("/todos").session(admin).param("_csrf", token)
                .param("title", "Smart date fixture").param("category", "デザイン").param("priority", "2")
                .param("dueDateText", "明日"))
                .andExpect(redirectedUrl("/todos"));
        long id = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Smart date fixture'", Long.class);
        var mapper = context.getBean(TodoMapper.class);
        assertThat(mapper.findById(id, null).getDueDate()).isEqualTo(tomorrow);
        mvc.perform(get("/todos/{id}/edit", id).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("dueDateText")));
        mvc.perform(post("/todos/{id}/confirm", id).session(admin).param("_csrf", token)
                .param("title", "Smart date fixture").param("category", "デザイン").param("priority", "2")
                .param("completed", "false").param("dueDateText", "3日後"))
                .andExpect(view().name("edit-confirm"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(today.plusDays(3).toString())));
        mvc.perform(post("/todos/{id}", id).session(admin).param("_csrf", token)
                .param("title", "Smart date fixture").param("category", "デザイン").param("priority", "2")
                .param("completed", "false").param("dueDateText", "3日後").param("dueDate", "2000-01-01"))
                .andExpect(redirectedUrl("/todos"));
        assertThat(mapper.findById(id, null).getDueDate()).isEqualTo(today.plusDays(3));
        mvc.perform(post("/todos/{id}", id).session(admin).param("_csrf", token)
                .param("title", "Smart date fixture").param("dueDateText", "2月30日"))
                .andExpect(view().name("edit"));
        assertThat(mapper.findById(id, null).getDueDate()).isEqualTo(today.plusDays(3));
    }

    @Test
    @Transactional
    void dependenciesRejectCyclesRespectOwnershipAndTrackBlocking() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        long adminId = users.findByUsername("administrator").getId();
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES (?, ?, 'USER')",
                "dependency-member", encoder.encode("dependency-test-password"));
        long memberId = users.findByUsername("dependency-member").getId();
        jdbc.update("INSERT INTO todos (title, user_id) VALUES ('Dependency A', ?), ('Dependency B', ?), ('Dependency C', ?), ('Dependency D', ?), ('Dependency own', ?)",
                adminId, adminId, adminId, adminId, memberId);
        long a = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Dependency A'", Long.class);
        long b = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Dependency B'", Long.class);
        long c = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Dependency C'", Long.class);
        long d = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Dependency D'", Long.class);
        long own = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Dependency own'", Long.class);
        var page = mvc.perform(get("/todos/{id}", c).session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("dependency-graph")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("task-dependencies.js"))).andReturn();
        String token = csrf(page);
        mvc.perform(get("/api/todo/{id}/dependencies", c)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/todo/{id}/dependencies", b).session(admin).contentType("application/json")
                .header("X-Requested-With", "XMLHttpRequest").content("{\"prerequisiteId\":" + a + "}"))
                .andExpect(status().isForbidden());
        for (long[] edge : List.of(new long[]{a, b}, new long[]{b, c}, new long[]{a, c}, new long[]{a, d})) {
            mvc.perform(post("/api/todo/{id}/dependencies", edge[1]).session(admin).contentType("application/json")
                    .header("X-Requested-With", "XMLHttpRequest").header("X-CSRF-TOKEN", token)
                    .content("{\"prerequisiteId\":" + edge[0] + "}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.success").value(true));
        }
        mvc.perform(get("/api/todo/{id}/dependencies", c).session(admin))
                .andExpect(jsonPath("$.data.blocked").value(true)).andExpect(jsonPath("$.data.prerequisites.length()").value(2))
                .andExpect(jsonPath("$.data.nodes.length()").value(4)).andExpect(jsonPath("$.data.edges.length()").value(4));
        mvc.perform(get("/todos/{id}", c).session(admin)).andExpect(model().attribute("dependencyBlocked", true));
        for (long prerequisite : List.of(c, a)) {
            mvc.perform(post("/api/todo/{id}/dependencies", a).session(admin).contentType("application/json")
                    .content("{\"prerequisiteId\":" + prerequisite + "}"))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("循環する依存関係は追加できません。"));
        }
        mvc.perform(post("/api/todo/{id}/dependencies", b).session(admin).contentType("application/json")
                .content("{\"prerequisiteId\":" + a + "}" )).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_dependencies WHERE task_id IN (?, ?, ?, ?)",
                Integer.class, a, b, c, d)).isEqualTo(4);
        context.getBean(TodoMapper.class).setParentCompleted(a, true);
        mvc.perform(get("/api/todo/{id}/dependencies", c).session(admin)).andExpect(jsonPath("$.data.blocked").value(true));
        context.getBean(TodoMapper.class).setParentCompleted(b, true);
        mvc.perform(get("/api/todo/{id}/dependencies", c).session(admin)).andExpect(jsonPath("$.data.blocked").value(false));
        mvc.perform(get("/todos/{id}", c).session(admin)).andExpect(model().attribute("dependencyBlocked", false));
        mvc.perform(post("/api/todo/{id}/dependencies", own).session(admin).contentType("application/json")
                .content("{\"prerequisiteId\":" + a + "}" )).andExpect(status().isCreated());
        var member = login(mvc, "dependency-member", "dependency-test-password");
        mvc.perform(get("/api/todo/{id}/dependencies", a).session(member)).andExpect(status().isNotFound());
        mvc.perform(get("/api/todo/{id}/dependencies", own).session(member))
                .andExpect(jsonPath("$.data.prerequisites[0].accessible").value(false))
                .andExpect(jsonPath("$.data.prerequisites[0].title").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Dependency A"))));
        mvc.perform(post("/api/todo/{id}/dependencies", own).session(member).contentType("application/json")
                .content("{\"prerequisiteId\":" + b + "}" )).andExpect(status().isNotFound());
        mvc.perform(delete("/api/todo/{id}/dependencies/{prerequisiteId}", a, own).session(member)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/todo/{id}/dependencies/{prerequisiteId}", own, a).session(member)).andExpect(status().isNoContent());
        mvc.perform(delete("/api/todo/{id}/dependencies/{prerequisiteId}", own, a).session(member)).andExpect(status().isNoContent());
        mvc.perform(post("/api/todo/{id}/dependencies", c).session(admin).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/todo/{id}/dependencies", c).session(admin).contentType("application/json").content("{\"prerequisiteId\":-1}"))
                .andExpect(status().isBadRequest());
        context.getBean(TodoMapper.class).insertSubtask(a, "Dependency child");
        long child = jdbc.queryForObject("SELECT id FROM todos WHERE parent_id = ?", Long.class, a);
        mvc.perform(post("/api/todo/{id}/dependencies", c).session(admin).contentType("application/json")
                .content("{\"prerequisiteId\":" + child + "}" )).andExpect(status().isNotFound());
        context.getBean(TodoMapper.class).deleteById(b, null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_dependencies WHERE task_id = ? OR prerequisite_id = ?", Integer.class, b, b)).isZero();
        context.getBean(TodoMapper.class).deleteById(a, null);
        mvc.perform(get("/api/todo/{id}/dependencies", c).session(admin))
                .andExpect(jsonPath("$.data.blocked").value(false)).andExpect(jsonPath("$.data.prerequisites.length()").value(0));
    }

    @Test
    void simultaneousDependencyAdditionsCannotCreateACycle() throws Exception {
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES ('dependency-concurrent', 'unused-test-hash', 'USER')");
        var actor = new AccountPrincipal(users.findByUsername("dependency-concurrent"));
        jdbc.update("INSERT INTO todos (title, user_id) VALUES ('Concurrent dependency A', ?), ('Concurrent dependency B', ?)", actor.getId(), actor.getId());
        var ids = jdbc.queryForList("SELECT id FROM todos WHERE user_id = ? ORDER BY id", Long.class, actor.getId());
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        var service = context.getBean(DependencyService.class);
        try {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (int index = 0; index < 2; index++) {
                long taskId = ids.get(index);
                long prerequisiteId = ids.get(1 - index);
                futures.add(executor.submit(() -> {
                    start.await();
                    try {
                        service.add(taskId, prerequisiteId, actor);
                        return "added";
                    } catch (DependencyService.CycleException cycle) {
                        return "cycle";
                    }
                }));
            }
            start.countDown();
            assertThat(List.of(futures.get(0).get(15, java.util.concurrent.TimeUnit.SECONDS),
                    futures.get(1).get(15, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder("added", "cycle");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_dependencies WHERE task_id IN (?, ?)", Integer.class, ids.get(0), ids.get(1))).isEqualTo(1);
        } finally {
            executor.shutdownNow();
            jdbc.update("DELETE FROM users WHERE id = ?", actor.getId());
        }
    }

    @Test
    @Transactional
    void mergesTasksAndAllRelatedDataThroughTheConfirmationScreen() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        long adminId = users.findByUsername("administrator").getId();
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES (?, ?, 'USER')",
                "merge-member", encoder.encode("merge-test-password"));
        long ownerId = users.findByUsername("merge-member").getId();
        jdbc.update("INSERT INTO todos (title, detail, category, priority, due_date, user_id) VALUES ('Merge target fixture', ?, 'デザイン', 3, '2027-02-01', ?), ('Merge source fixture', ?, '資格', 1, '2026-12-25', ?), ('Merge prerequisite fixture', NULL, '資格', 2, NULL, ?), ('Merge successor fixture', NULL, '資格', 2, NULL, ?)",
                "先".repeat(255), ownerId, "元".repeat(255), adminId, adminId, adminId);
        long target = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge target fixture'", Long.class);
        long source = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge source fixture'", Long.class);
        long prerequisite = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge prerequisite fixture'", Long.class);
        long successor = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge successor fixture'", Long.class);
        var mapper = context.getBean(TodoMapper.class);
        mapper.insertSubtask(target, "Target child");
        mapper.insertSubtask(source, "Source child");
        var tags = context.getBean(TagService.class);
        tags.save(target, List.of("Merge shared tag", "Merge target tag"));
        tags.save(source, List.of("Merge shared tag", "Merge source tag"));
        var edges = context.getBean(DependencyMapper.class);
        edges.insert(source, prerequisite);
        edges.insert(successor, source);
        edges.insert(successor, target);
        edges.insert(target, source);
        var member = login(mvc, "merge-member", "merge-test-password");
        var memberPage = mvc.perform(get("/todos/merge").session(member)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Merge source fixture")))).andReturn();
        mvc.perform(post("/todos/merge").session(member).param("_csrf", csrf(memberPage))
                .param("targetId", "" + target).param("sourceId", "" + source)).andExpect(status().isNotFound());
        var page = mvc.perform(get("/todos/merge").session(admin).param("targetId", "" + target))
                .andExpect(status().isOk()).andExpect(view().name("merge")).andReturn();
        String token = csrf(page);
        byte[] fileData = "merge attachment contents".getBytes(StandardCharsets.UTF_8);
        mvc.perform(multipart("/todos/{id}/attachments", source)
                .file(new MockMultipartFile("file", "merge.txt", "text/plain", fileData))
                .session(admin).param("_csrf", token)).andExpect(status().is3xxRedirection());
        long attachmentId = jdbc.queryForObject("SELECT id FROM todo_attachments WHERE todo_id = ?", Long.class, source);
        String storageName = jdbc.queryForObject("SELECT storage_name FROM todo_attachments WHERE id = ?", String.class, attachmentId);
        mvc.perform(post("/todos/merge/confirm").session(admin).param("_csrf", token)
                .param("targetId", "" + target).param("sourceId", "" + source))
                .andExpect(view().name("merge-confirm"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("統合して元タスクを削除")));
        mvc.perform(post("/todos/merge").session(admin).param("targetId", "" + target).param("sourceId", "" + source))
                .andExpect(status().isForbidden());
        mvc.perform(post("/todos/merge").session(admin).param("_csrf", token)
                .param("targetId", "" + target).param("sourceId", "" + source))
                .andExpect(redirectedUrl("/todos")).andExpect(flash().attribute("message", "merge.success"));
        Todo merged = mapper.findById(target, null);
        String detail = "先".repeat(255) + "\n\n" + "元".repeat(255);
        assertThat(merged.getDetail()).isEqualTo(detail);
        assertThat(merged.getTitle()).isEqualTo("Merge target fixture");
        assertThat(merged.getCategory()).isEqualTo("デザイン");
        assertThat(merged.getPriority()).isEqualTo(1);
        assertThat(merged.getDueDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 25));
        assertThat(merged.getCompleted()).isFalse();
        assertThat(mapper.findById(source, null)).isNull();
        assertThat(mapper.findSubtasks(target)).extracting(Todo::getTitle).containsExactly("Target child", "Source child");
        assertThat(jdbc.queryForList("SELECT DISTINCT user_id FROM todos WHERE parent_id = ?", Long.class, target)).containsExactly(ownerId);
        assertThat(tags.findNames(target)).containsExactly("Merge shared tag", "Merge source tag", "Merge target tag");
        assertThat(tags.findNames(source)).isEmpty();
        assertThat(edges.findEdges()).contains(new DependencyMapper.Edge(prerequisite, target), new DependencyMapper.Edge(target, successor));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_dependencies WHERE task_id = ? OR prerequisite_id = ?", Integer.class, source, source)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM task_dependencies WHERE task_id = ? OR prerequisite_id = ?", Integer.class, target, target)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM merge_history WHERE target_id = ? AND source_id = ? AND merged_by = ?", Integer.class, target, source, adminId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT source_before FROM merge_history WHERE source_id = ?", String.class, source)).contains("Merge source fixture");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_history WHERE todo_id IN (?, ?) AND operation = 'MERGE'", Integer.class, target, source)).isEqualTo(2);
        assertThat(attachmentDirectory.resolve(storageName)).exists();
        mvc.perform(get("/todos/{id}/attachments/{attachmentId}", target, attachmentId).session(member))
                .andExpect(status().isOk()).andExpect(content().bytes(fileData));
        mvc.perform(get("/todos/{id}/edit", target).session(member)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<textarea")));
        mvc.perform(post("/todos/{id}/confirm", target).session(member).param("_csrf", csrf(memberPage))
                .param("title", merged.getTitle()).param("category", merged.getCategory()).param("priority", "1")
                .param("detail", detail).param("completed", "false")).andExpect(view().name("edit-confirm"));
        mvc.perform(post("/todos/merge").session(admin).param("_csrf", token)
                .param("targetId", "" + target).param("sourceId", "" + source)).andExpect(status().isNotFound());
        assertThat(mapper.findById(target, null).getDetail()).isEqualTo(detail);
    }

    @Test
    @Transactional
    void mergeRechecksDependenciesAtExecutionAndRejectsSelfMerges() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        var admin = login(mvc, "administrator", "admin-test-password");
        long owner = users.findByUsername("administrator").getId();
        jdbc.update("INSERT INTO todos (title, user_id) VALUES ('Merge cycle A', ?), ('Merge cycle B', ?), ('Merge cycle C', ?)", owner, owner, owner);
        var ids = jdbc.queryForList("SELECT id FROM todos WHERE title LIKE 'Merge cycle %' ORDER BY title", Long.class);
        long target = ids.get(0), middle = ids.get(1), source = ids.get(2);
        var page = mvc.perform(get("/todos/merge").session(admin)).andReturn();
        String token = csrf(page);
        mvc.perform(post("/todos/merge/confirm").session(admin).param("_csrf", token)
                .param("targetId", "" + target).param("sourceId", "" + source)).andExpect(view().name("merge-confirm"));
        var edges = context.getBean(DependencyMapper.class);
        edges.insert(middle, target);
        edges.insert(source, middle);
        mvc.perform(post("/todos/merge").session(admin).param("_csrf", token)
                .param("targetId", "" + target).param("sourceId", "" + source))
                .andExpect(view().name("merge")).andExpect(model().attributeHasErrors("selection"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("統合後に依存関係が循環")));
        mvc.perform(post("/todos/merge/confirm").session(admin).param("_csrf", token)
                .param("targetId", "" + target).param("sourceId", "" + target))
                .andExpect(view().name("merge")).andExpect(model().attributeHasErrors("selection"));
        mvc.perform(post("/todos/merge/confirm").session(admin).param("_csrf", token))
                .andExpect(view().name("merge")).andExpect(model().attributeHasFieldErrors("selection", "targetId", "sourceId"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todos WHERE id IN (?, ?, ?)", Integer.class, target, middle, source)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM merge_history WHERE source_id = ?", Integer.class, source)).isZero();
    }

    @Test
    void rollsBackEveryMergeChangeWhenHistoryCannotBeSaved() {
        jdbc.update("INSERT INTO users (username, password_hash, role) VALUES ('merge-rollback', 'unused-test-hash', 'USER')");
        var actor = new AccountPrincipal(users.findByUsername("merge-rollback"));
        jdbc.update("INSERT INTO todos (title, detail, priority, user_id) VALUES ('Merge rollback target', 'Target', 3, ?), ('Merge rollback source', 'Source', 1, ?), ('Merge rollback prerequisite', NULL, 2, ?)", actor.getId(), actor.getId(), actor.getId());
        long target = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge rollback target'", Long.class);
        long source = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge rollback source'", Long.class);
        long prerequisite = jdbc.queryForObject("SELECT id FROM todos WHERE title = 'Merge rollback prerequisite'", Long.class);
        context.getBean(TodoMapper.class).insertSubtask(source, "Merge rollback child");
        context.getBean(TagService.class).save(source, List.of("Merge rollback tag"));
        context.getBean(DependencyMapper.class).insert(source, prerequisite);
        jdbc.update("INSERT INTO todo_attachments (todo_id, original_name, storage_name, size_bytes) VALUES (?, 'rollback.txt', ?, 1)", source, java.util.UUID.randomUUID().toString());
        jdbc.execute("ALTER TABLE merge_history ADD CONSTRAINT reject_test_merge CHECK (source_id <> " + source + ")");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> context.getBean(TodoMergeService.class).merge(target, source, actor))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            var mapper = context.getBean(TodoMapper.class);
            assertThat(mapper.findById(source, actor.getId()).getDetail()).isEqualTo("Source");
            assertThat(mapper.findById(target, actor.getId()).getDetail()).isEqualTo("Target");
            assertThat(mapper.findById(target, actor.getId()).getPriority()).isEqualTo(3);
            assertThat(mapper.findSubtasks(source)).hasSize(1);
            assertThat(mapper.findSubtasks(target)).isEmpty();
            assertThat(context.getBean(TagMapper.class).findNames(target)).isEmpty();
            assertThat(context.getBean(TagMapper.class).findNames(source)).containsExactly("Merge rollback tag");
            assertThat(context.getBean(DependencyMapper.class).findEdges()).contains(new DependencyMapper.Edge(prerequisite, source));
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_attachments WHERE todo_id = ?", Integer.class, source)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM merge_history WHERE source_id = ?", Integer.class, source)).isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM todo_history WHERE todo_id IN (?, ?) AND operation = 'MERGE'", Integer.class, target, source)).isZero();
        } finally {
            jdbc.execute("ALTER TABLE merge_history DROP CONSTRAINT reject_test_merge");
            jdbc.update("DELETE FROM users WHERE id = ?", actor.getId());
            jdbc.update("DELETE FROM tags WHERE name = 'Merge rollback tag'");
        }
    }

    private org.springframework.mock.web.MockHttpSession login(MockMvc mvc, String username, String password)
            throws Exception {
        var loginPage = mvc.perform(get("/login")).andExpect(status().isOk()).andReturn();
        var session = (org.springframework.mock.web.MockHttpSession) loginPage.getRequest().getSession(false);
        var result = mvc.perform(post("/login").session(Objects.requireNonNull(session))
                .param("_csrf", csrf(loginPage)).param("username", username).param("password", password))
                .andExpect(redirectedUrl("/")).andReturn();
        return (org.springframework.mock.web.MockHttpSession) result.getRequest().getSession(false);
    }

    private String csrf(MvcResult result) {
        return ((org.springframework.security.web.csrf.CsrfToken) result.getRequest().getAttribute("_csrf")).getToken();
    }
}
