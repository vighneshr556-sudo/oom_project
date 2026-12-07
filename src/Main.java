import engine.ForecastEngine;
import java.awt.GraphicsEnvironment;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import service.AdminAuthenticator;
import service.AlertNotificationManager;
import service.DisruptionService;
import service.ForecastRepository;
import simulation.TelemetrySimulator;
import ui.DashboardUIController;

/** SRS 4.1: assembles the application and starts either Swing or the scripted corridor demonstration. */
public final class Main {
    private Main() {}

    public static void main(String[] args) {
        boolean demo = args.length == 1 && "--demo".equals(args[0]);
        if (args.length != 0 && !demo) {
            throw new IllegalArgumentException("Usage: java Main [--demo]");
        }
        if (!demo && GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("Swing requires a display. Run with --demo for the console simulation.");
        }

        ForecastEngine engine = new ForecastEngine(new ForecastRepository());
        LocalDateTime start = LocalDateTime.now(ZoneId.of("Asia/Kolkata")).truncatedTo(ChronoUnit.MINUTES);
        TelemetrySimulator simulator = new TelemetrySimulator(engine, start);
        String configuredPassword = System.getenv("COACHING_ADMIN_PASSWORD");
        char[] secret = configuredPassword == null || configuredPassword.isEmpty()
                ? newAdminPassword() : configuredPassword.toCharArray();
        AdminAuthenticator authenticator = new AdminAuthenticator(secret);
        DisruptionService disruptions = new DisruptionService(engine, authenticator, simulator.sections());
        double alertThreshold = alertThreshold();
        if (demo) {
            try (simulator) {
                runDemo(engine, simulator, authenticator, disruptions, secret, alertThreshold);
            } finally {
                Arrays.fill(secret, '\0');
            }
            return;
        }

        if (configuredPassword == null || configuredPassword.isEmpty()) {
            System.out.print("Local admin sign-in: admin / ");
            for (char character : secret) {
                System.out.print(character);
            }
            System.out.println();
        }
        Arrays.fill(secret, '\0');
        SwingUtilities.invokeLater(() -> {
            UIManager.put("swing.boldMetal", false);
            DashboardUIController dashboard = new DashboardUIController(engine, disruptions, authenticator, simulator);
            engine.addObserver(dashboard);
            engine.addObserver(new AlertNotificationManager(alertThreshold, System.out, dashboard::appendAlert));
            engine.trainNumbers().forEach(number -> engine.recalculate(number, start));
            dashboard.show();
            simulator.start();
        });
    }

    private static void runDemo(ForecastEngine engine, TelemetrySimulator simulator, AdminAuthenticator authenticator,
                                DisruptionService disruptions, char[] secret, double threshold) {
        engine.addObserver(new AlertNotificationManager(threshold, System.out, message -> {}));
        var session = authenticator.login("admin", secret).orElseThrow();
        engine.trainNumbers().forEach(number -> engine.recalculate(number, simulator.now()));
        simulator.advance(30);
        var section = simulator.sections().get(2);
        var before = engine.view("12027").orElseThrow().update().forecasts();
        int affected = disruptions.applyDisruption(session, section.sectionId(), 1.4, 65.0, simulator.now());
        var after = engine.view("12027").orElseThrow().update().forecasts();
        System.out.printf("Disruption on %s updated %d trains. Shatabdi destination ETA changed from %s to %s (IST).%n",
                section.sectionId(), affected, before.get(before.size() - 1).predictedEta().truncatedTo(ChronoUnit.SECONDS),
                after.get(after.size() - 1).predictedEta().truncatedTo(ChronoUnit.SECONDS));
        simulator.advance(500);
        for (String number : engine.trainNumbers()) {
            System.out.println("Train " + number + ": " + engine.view(number).orElseThrow().state());
        }
        var accuracy = disruptions.accuracy(session);
        System.out.printf(Locale.ROOT, "MAE %.2f minutes across %,d matched predictions.%n",
                accuracy.meanAbsoluteErrorMinutes().orElseThrow(), accuracy.matchedPredictions());
        authenticator.logout(session);
    }

    private static char[] newAdminPassword() {
        byte[] bytes = new byte[8];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes).toCharArray();
    }

    private static double alertThreshold() {
        String configured = System.getenv("COACHING_ALERT_MINUTES");
        double threshold = configured == null || configured.isBlank()
                ? AlertNotificationManager.DEFAULT_THRESHOLD_MINUTES : Double.parseDouble(configured);
        if (!Double.isFinite(threshold) || threshold < 0) {
            throw new IllegalArgumentException("COACHING_ALERT_MINUTES must be finite and nonnegative.");
        }
        return threshold;
    }
}
