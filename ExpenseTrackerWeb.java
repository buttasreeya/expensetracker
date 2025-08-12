
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpExchange;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ExpenseTrackerWeb {
    private static final String DATA_FILE = "expenses.txt";
    private static List<Expense> expenses = new ArrayList<>();
    private static DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    static class Expense {
        String name;
        double amount;
        LocalDate date;
        String category;

        Expense(String name, double amount, LocalDate date, String category) {
            this.name = name;
            this.amount = amount;
            this.date = date;
            this.category = category;
        }
    }

    public static void main(String[] args) throws IOException {
        loadExpenses();
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);

        // Home page
        server.createContext("/", exchange -> {
            Map<String, String> params = queryToMap(exchange.getRequestURI().getRawQuery());
            Integer filterYear = params.containsKey("year") && !params.get("year").isEmpty() ? Integer.parseInt(params.get("year")) : null;
            Integer filterMonth = params.containsKey("month") && !params.get("month").isEmpty() ? Integer.parseInt(params.get("month")) : null;
            String filterCategory = params.getOrDefault("category", "");

            List<Expense> filtered = filterExpenses(filterYear, filterMonth, filterCategory);

            StringBuilder html = new StringBuilder();
            html.append("<!DOCTYPE html><html><head><meta charset='UTF-8'>")
                .append("<title>Expense Tracker</title>")
                .append("<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>")
                .append("</head><body class='p-4'><div class='container'>")
                .append("<h1 class='mb-4'>Expense Tracker</h1>");

            // Add expense form
            html.append("<form method='POST' action='/add' class='mb-4 row g-2'>")
                .append("<div class='col-md-3'><input type='text' name='name' class='form-control' placeholder='Expense Name' required></div>")
                .append("<div class='col-md-2'><input type='number' step='0.01' name='amount' class='form-control' placeholder='Amount' required></div>")
                .append("<div class='col-md-3'><input type='date' name='date' class='form-control' required></div>")
                .append("<div class='col-md-2'><select name='category' class='form-select' required>")
                .append("<option value=''>Select Category</option>")
                .append("<option>Food</option>")
                .append("<option>Travel</option>")
                .append("<option>Bills</option>")
                .append("<option>Others</option>")
                .append("</select></div>")
                .append("<div class='col-md-2'><button class='btn btn-primary w-100'>Add</button></div></form>");

            // Filter form + Export button
            html.append("<form method='GET' action='/' class='mb-4 row g-2'>")
                .append("<div class='col-md-3'><input type='number' name='year' class='form-control' placeholder='Year' value='").append(filterYear != null ? filterYear : "").append("'></div>")
                .append("<div class='col-md-2'><input type='number' name='month' class='form-control' placeholder='Month (1-12)' value='").append(filterMonth != null ? filterMonth : "").append("'></div>")
                .append("<div class='col-md-3'><select name='category' class='form-select'>")
                .append("<option value=''>All Categories</option>");
            for (String cat : List.of("Food", "Travel", "Bills", "Others")) {
                html.append("<option ").append(cat.equalsIgnoreCase(filterCategory) ? "selected" : "").append(">")
                    .append(cat).append("</option>");
            }
            html.append("</select></div>")
                .append("<div class='col-md-2'><button class='btn btn-secondary w-100'>Filter</button></div>")
                .append("</form>");

            // CSV export link
            html.append("<a class='btn btn-success mb-3' href='/export")
                .append("?year=").append(filterYear != null ? filterYear : "")
                .append("&month=").append(filterMonth != null ? filterMonth : "")
                .append("&category=").append(filterCategory != null ? filterCategory : "")
                .append("'>Export CSV</a>");

            // Total
            double total = filtered.stream().mapToDouble(e -> e.amount).sum();
            html.append("<h4>Total: ₹").append(String.format("%.2f", total)).append("</h4>");

            // Table
            html.append("<table class='table table-bordered'><thead><tr><th>#</th><th>Name</th><th>Amount</th><th>Date</th><th>Category</th><th>Action</th></tr></thead><tbody>");
            for (int i = 0; i < filtered.size(); i++) {
                Expense e = filtered.get(i);
                int index = expenses.indexOf(e);
                html.append("<tr>")
                    .append("<td>").append(i + 1).append("</td>")
                    .append("<td>").append(e.name).append("</td>")
                    .append("<td>₹").append(String.format("%.2f", e.amount)).append("</td>")
                    .append("<td>").append(e.date).append("</td>")
                    .append("<td>").append(e.category).append("</td>")
                    .append("<td>")
                    .append("<a class='btn btn-warning btn-sm' href='/edit?id=").append(index).append("'>Edit</a> ")
                    .append("<a class='btn btn-danger btn-sm' href='/delete?id=").append(index).append("'>Delete</a>")
                    .append("</td>")
                    .append("</tr>");
            }
            html.append("</tbody></table></div></body></html>");

            sendHtml(exchange, html.toString());
        });

        // Add expense
        server.createContext("/add", exchange -> {
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                Map<String, String> form = parseForm(exchange);
                expenses.add(new Expense(
                        form.get("name"),
                        Double.parseDouble(form.get("amount")),
                        LocalDate.parse(form.get("date"), dateFormat),
                        form.get("category")
                ));
                saveExpenses();
            }
            redirect(exchange, "/");
        });

        // Delete expense
        server.createContext("/delete", exchange -> {
            Map<String, String> params = queryToMap(exchange.getRequestURI().getRawQuery());
            if (params.containsKey("id")) {
                int id = Integer.parseInt(params.get("id"));
                if (id >= 0 && id < expenses.size()) {
                    expenses.remove(id);
                    saveExpenses();
                }
            }
            redirect(exchange, "/");
        });

        // Edit expense form
        server.createContext("/edit", exchange -> {
            Map<String, String> params = queryToMap(exchange.getRequestURI().getRawQuery());
            if (params.containsKey("id")) {
                int id = Integer.parseInt(params.get("id"));
                if (id >= 0 && id < expenses.size()) {
                    Expense e = expenses.get(id);
                    String html = "<!DOCTYPE html><html><head><meta charset='UTF-8'>" +
                            "<title>Edit Expense</title>" +
                            "<link rel='stylesheet' href='https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css'>" +
                            "</head><body class='p-4'><div class='container'>" +
                            "<h1>Edit Expense</h1>" +
                            "<form method='POST' action='/update?id=" + id + "'>" +
                            "<div class='mb-3'><label>Name</label><input type='text' name='name' class='form-control' value='" + e.name + "' required></div>" +
                            "<div class='mb-3'><label>Amount</label><input type='number' step='0.01' name='amount' class='form-control' value='" + e.amount + "' required></div>" +
                            "<div class='mb-3'><label>Date</label><input type='date' name='date' class='form-control' value='" + e.date + "' required></div>" +
                            "<div class='mb-3'><label>Category</label><select name='category' class='form-select' required>";
                    for (String cat : List.of("Food", "Travel", "Bills", "Others")) {
                        html += "<option " + (cat.equalsIgnoreCase(e.category) ? "selected" : "") + ">" + cat + "</option>";
                    }
                    html += "</select></div>" +
                            "<button class='btn btn-success'>Update</button> " +
                            "<a href='/' class='btn btn-secondary'>Cancel</a>" +
                            "</form></div></body></html>";
                    sendHtml(exchange, html);
                    return;
                }
            }
            redirect(exchange, "/");
        });

        // Update expense
        server.createContext("/update", exchange -> {
            Map<String, String> params = queryToMap(exchange.getRequestURI().getRawQuery());
            if (params.containsKey("id") && "POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                int id = Integer.parseInt(params.get("id"));
                if (id >= 0 && id < expenses.size()) {
                    Map<String, String> form = parseForm(exchange);
                    expenses.set(id, new Expense(
                            form.get("name"),
                            Double.parseDouble(form.get("amount")),
                            LocalDate.parse(form.get("date"), dateFormat),
                            form.get("category")
                    ));
                    saveExpenses();
                }
            }
            redirect(exchange, "/");
        });

        // Export CSV
        server.createContext("/export", exchange -> {
            Map<String, String> params = queryToMap(exchange.getRequestURI().getRawQuery());
            Integer year = params.containsKey("year") && !params.get("year").isEmpty() ? Integer.parseInt(params.get("year")) : null;
            Integer month = params.containsKey("month") && !params.get("month").isEmpty() ? Integer.parseInt(params.get("month")) : null;
            String category = params.getOrDefault("category", "");

            List<Expense> filtered = filterExpenses(year, month, category);

            StringBuilder csv = new StringBuilder("Name,Amount,Date,Category\n");
            for (Expense e : filtered) {
                csv.append(e.name).append(",").append(e.amount).append(",").append(e.date).append(",").append(e.category).append("\n");
            }

            byte[] bytes = csv.toString().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/csv");
            exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"expenses.csv\"");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.setExecutor(null);
        server.start();
        System.out.println("Server running at http://localhost:8080");
    }

    private static List<Expense> filterExpenses(Integer year, Integer month, String category) {
        List<Expense> filtered = new ArrayList<>();
        for (Expense e : expenses) {
            if ((year == null || e.date.getYear() == year) &&
                (month == null || e.date.getMonthValue() == month) &&
                (category.isEmpty() || e.category.equalsIgnoreCase(category))) {
                filtered.add(e);
            }
        }
        return filtered;
    }

    private static void sendHtml(HttpExchange exchange, String html) throws IOException {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().add("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }

    private static Map<String, String> queryToMap(String query) {
        Map<String, String> map = new HashMap<>();
        if (query != null) {
            for (String param : query.split("&")) {
                String[] pair = param.split("=");
                if (pair.length > 1) {
                    map.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
                } else {
                    map.put(pair[0], "");
                }
            }
        }
        return map;
    }

    private static Map<String, String> parseForm(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return queryToMap(body);
    }

    private static void loadExpenses() {
        File file = new File(DATA_FILE);
        if (file.exists()) {
            try (BufferedReader br = new BufferedReader(new FileReader(file))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String[] parts = line.split(",", 4);
                    if (parts.length == 4) {
                        expenses.add(new Expense(parts[0], Double.parseDouble(parts[1]), LocalDate.parse(parts[2]), parts[3]));
                    }
                }
            } catch (IOException e) {
                System.out.println("Error loading expenses: " + e.getMessage());
            }
        }
    }

    private static void saveExpenses() {
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(DATA_FILE))) {
            for (Expense e : expenses) {
                bw.write(e.name + "," + e.amount + "," + e.date + "," + e.category);
                bw.newLine();
            }
        } catch (IOException e) {
            System.out.println("Error saving expenses: " + e.getMessage());
        }
    }
}
