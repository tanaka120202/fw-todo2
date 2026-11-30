package com.example.todoapp2;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** CSVから行単位で内容を検証し、有効なToDoだけを一括登録します。 */
@Service
public class TodoCsvImportService {
    private static final Set<String> ALLOWED_HEADERS = Set.of("title", "detail", "category", "priority", "dueDate", "completed");
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE
            .withResolverStyle(ResolverStyle.STRICT);

    private final TodoMapper todos;
    private final TodoAuditService audit;
    private final TodoChangeMapper changes;

    public TodoCsvImportService(TodoMapper todos, TodoAuditService audit, TodoChangeMapper changes) {
        this.todos = todos;
        this.audit = audit;
        this.changes = changes;
    }

    /** 行番号付き結果を返し、エラーがあっても有効な行だけ登録します。 */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return new ImportResult(0, List.of(new RowError(0, "csv.file.required")));
        }
        AccountPrincipal actor = currentAccount();
        List<Todo> valid = new ArrayList<>();
        List<RowError> errors = new ArrayList<>();
        try (var reader = new CsvRecordReader(new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)))) {
            CsvRecord headerRecord = reader.next();
            if (headerRecord == null) {
                return new ImportResult(0, List.of(new RowError(1, "csv.header.required")));
            }
            List<String> headers = new ArrayList<>(headerRecord.fields());
            if (!headers.isEmpty()) headers.set(0, headers.get(0).replaceFirst("^\\uFEFF", ""));
            Map<String, Integer> columns = validateHeaders(headers);
            if (columns == null) {
                return new ImportResult(0, List.of(new RowError(headerRecord.line(), "csv.header.invalid")));
            }

            CsvRecord record;
            int processed = 0;
            while ((record = reader.next()) != null) {
                if (record.fields().stream().allMatch(String::isBlank)) continue;
                if (++processed > 2000) {
                    errors.add(new RowError(record.line(), "csv.rows.limit"));
                    break;
                }
                Todo todo = validateRow(record, columns, errors);
                if (todo != null) valid.add(todo);
            }
        } catch (CsvFormatException exception) {
            errors.add(new RowError(exception.line(), "csv.row.malformed"));
        } catch (IOException exception) {
            errors.add(new RowError(0, "csv.file.read.failed"));
        }

        if (!valid.isEmpty()) {
            String operationId = audit.recordAttempt("CSV_IMPORT", null);
            for (int offset = 0; offset < valid.size(); offset += 500) {
                List<Todo> batch = valid.subList(offset, Math.min(offset + 500, valid.size()));
                todos.insertBatch(batch, actor.getId());
                for (Todo todo : batch) {
                    changes.insertHistory(operationId, todo.getId(), "CSV_IMPORT");
                }
            }
        }
        return new ImportResult(valid.size(), List.copyOf(errors));
    }

    private Map<String, Integer> validateHeaders(List<String> headers) {
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String name = headers.get(i).strip();
            if (!ALLOWED_HEADERS.contains(name) || columns.putIfAbsent(name, i) != null) return null;
        }
        return columns.containsKey("title") && columns.containsKey("category") && columns.containsKey("priority")
                ? columns : null;
    }

    private Todo validateRow(CsvRecord record, Map<String, Integer> columns, List<RowError> errors) {
        List<String> values = record.fields();
        if (values.size() != columns.size()) {
            errors.add(new RowError(record.line(), "csv.columns.invalid"));
            return null;
        }
        String title = value(values, columns, "title");
        String category = value(values, columns, "category");
        String detail = value(values, columns, "detail");
        String priorityText = value(values, columns, "priority");
        String dateText = value(values, columns, "dueDate");
        String completedText = value(values, columns, "completed");
        List<String> rowErrors = new ArrayList<>();
        if (title.isBlank()) rowErrors.add("csv.title.required");
        else if (title.codePointCount(0, title.length()) > 255) rowErrors.add("csv.title.invalid");
        if (category.isBlank()) rowErrors.add("csv.category.required");
        else if (category.length() > 100) rowErrors.add("csv.category.invalid");
        if (detail.length() > 10000) rowErrors.add("csv.detail.invalid");

        Integer priority = null;
        try {
            priority = Integer.valueOf(priorityText);
            if (priority < 1 || priority > 3) rowErrors.add("csv.priority.invalid");
        } catch (NumberFormatException exception) {
            rowErrors.add("csv.priority.invalid");
        }
        LocalDate dueDate = null;
        if (!dateText.isBlank()) {
            try {
                dueDate = LocalDate.parse(dateText, DATE_FORMAT);
            } catch (DateTimeParseException exception) {
                rowErrors.add("csv.date.invalid");
            }
        }
        boolean completed = false;
        if (!completedText.isBlank()) {
            if ("true".equalsIgnoreCase(completedText)) completed = true;
            else if (!"false".equalsIgnoreCase(completedText)) rowErrors.add("csv.completed.invalid");
        }
        if (!rowErrors.isEmpty()) {
            for (String code : rowErrors) errors.add(new RowError(record.line(), code));
            return null;
        }
        Todo todo = new Todo();
        todo.setTitle(title);
        todo.setDetail(detail.isEmpty() ? null : detail);
        todo.setCategory(category);
        todo.setPriority(priority);
        todo.setDueDate(dueDate);
        todo.setCompleted(completed);
        return todo;
    }

    private String value(List<String> fields, Map<String, Integer> columns, String name) {
        Integer index = columns.get(name);
        return index == null ? "" : fields.get(index).strip();
    }

    private AccountPrincipal currentAccount() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal account) return account;
        throw new AccessDeniedException("ログインが必要です。");
    }

    public record RowError(int line, String code) { }
    public record ImportResult(int imported, List<RowError> errors) { }
    private record CsvRecord(int line, List<String> fields) { }

    /** RFC 4180形式のカンマ、二重引用符、引用符内改行に対応する読み取り器です。 */
    private static final class CsvRecordReader implements AutoCloseable {
        private final PushbackReader reader;
        private int line = 1;

        private CsvRecordReader(BufferedReader reader) {
            this.reader = new PushbackReader(reader, 1);
        }

        private CsvRecord next() throws IOException, CsvFormatException {
            int startLine = line;
            List<String> fields = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            boolean afterQuote = false;
            boolean touched = false;
            int c;
            while ((c = reader.read()) != -1) {
                touched = true;
                if (quoted) {
                    if (c == '"') {
                        int next = reader.read();
                        if (next == '"') field.append('"');
                        else {
                            quoted = false;
                            afterQuote = true;
                            if (next != -1) reader.unread(next);
                        }
                    } else if (c == '\r' || c == '\n') {
                        if (c == '\r') {
                            int next = reader.read();
                            if (next != '\n' && next != -1) reader.unread(next);
                        }
                        field.append('\n');
                        line++;
                    } else field.append((char) c);
                    continue;
                }
                if (afterQuote && c != ',' && c != '\r' && c != '\n') {
                    throw new CsvFormatException(startLine);
                }
                if (c == '"') {
                    if (field.length() != 0 || afterQuote) throw new CsvFormatException(startLine);
                    quoted = true;
                } else if (c == ',') {
                    fields.add(field.toString());
                    field.setLength(0);
                    afterQuote = false;
                } else if (c == '\r' || c == '\n') {
                    if (c == '\r') {
                        int next = reader.read();
                        if (next != '\n' && next != -1) reader.unread(next);
                    }
                    line++;
                    fields.add(field.toString());
                    return new CsvRecord(startLine, List.copyOf(fields));
                } else {
                    if (afterQuote) throw new CsvFormatException(startLine);
                    field.append((char) c);
                }
            }
            if (!touched && fields.isEmpty() && field.isEmpty()) return null;
            if (quoted) throw new CsvFormatException(startLine);
            fields.add(field.toString());
            return new CsvRecord(startLine, List.copyOf(fields));
        }

        @Override public void close() throws IOException { reader.close(); }
    }

    private static final class CsvFormatException extends Exception {
        private final int line;
        private CsvFormatException(int line) { this.line = line; }
        private int line() { return line; }
    }
}
