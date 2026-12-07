package ui;

import engine.DelayObserver;
import engine.ForecastEngine;
import engine.ForecastEngine.StopView;
import engine.ForecastEngine.TrainView;
import engine.ForecastUpdate;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.AbstractTableModel;
import model.ETAForecast;
import model.TrackSection;
import service.AdminAuthenticator;
import service.AdminAuthenticator.AdminSession;
import service.DisruptionService;
import service.ForecastRepository.Accuracy;
import simulation.TelemetrySimulator;

/** SRS 4.1, NFR 7.1 and NFR 7.5: passenger timeline and authenticated disruption console. */
public final class DashboardUIController implements DelayObserver {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd MMM HH:mm:ss", Locale.ENGLISH);
    private static final Color INK = new Color(27, 44, 65);
    private static final Color GREEN = new Color(207, 243, 224);
    private static final Color AMBER = new Color(255, 231, 169);
    private static final Color RED = new Color(255, 211, 217);
    private static final int ALERT_LINES = 150;

    private final ForecastEngine engine;
    private final DisruptionService disruptions;
    private final AdminAuthenticator authenticator;
    private final TelemetrySimulator simulator;
    private final JFrame window = new JFrame("Coaching Train ETA");
    private final JTextField trainSearch = new JTextField(9);
    private final JLabel trainHeading = new JLabel(" ");
    private final JLabel status = new JLabel(" ");
    private final JLabel accuracy = new JLabel(" ");
    private final JLabel adminMessage = new JLabel(" ");
    private final JTextArea alertFeed = new JTextArea(5, 75);
    private final RouteTableModel routeModel = new RouteTableModel();
    private final JTable route = new JTable(routeModel);
    private final JPanel adminTools = new JPanel(new GridBagLayout());
    private final JPanel login = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
    private final JTextField username = new JTextField("admin", 9);
    private final JPasswordField password = new JPasswordField(14);
    private final JComboBox<TrackSection> sectionInput;
    private final JTextField congestion = new JTextField(10);
    private final JTextField restriction = new JTextField(10);
    private final JButton apply = new JButton("Apply disruption");
    private final AtomicBoolean refreshQueued = new AtomicBoolean();
    private AdminSession adminSession;
    private String displayedTrain;

    public DashboardUIController(ForecastEngine engine, DisruptionService disruptions,
                                 AdminAuthenticator authenticator, TelemetrySimulator simulator) {
        this.engine = engine;
        this.disruptions = disruptions;
        this.authenticator = authenticator;
        this.simulator = simulator;
        sectionInput = new JComboBox<>(simulator.sections().toArray(TrackSection[]::new));
        buildWindow();
    }

    public void show() {
        engine.trainNumbers().stream().findFirst().ifPresent(number -> {
            trainSearch.setText(number);
            search();
        });
        window.setVisible(true);
    }

    @Override
    public void onForecastUpdated(ForecastUpdate update) {
        if (refreshQueued.compareAndSet(false, true)) {
            SwingUtilities.invokeLater(() -> {
                refreshQueued.set(false);
                refreshRoute();
                refreshAccuracy();
            });
        }
    }

    /** UI channel for FR-5. The repository keeps the underlying prediction history. */
    public void appendAlert(String message) {
        SwingUtilities.invokeLater(() -> {
            alertFeed.append(message + "\n");
            if (alertFeed.getLineCount() > ALERT_LINES + 1) {
                try {
                    int remove = alertFeed.getLineEndOffset(0);
                    alertFeed.getDocument().remove(0, remove);
                } catch (javax.swing.text.BadLocationException error) {
                    throw new IllegalStateException(error);
                }
            }
            alertFeed.setCaretPosition(alertFeed.getDocument().getLength());
        });
    }

    private void buildWindow() {
        window.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                authenticator.logout(adminSession);
                simulator.close();
            }
        });
        JLabel title = new JLabel("Coaching Train ETA");
        title.setForeground(Color.WHITE);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 24f));
        JPanel banner = new JPanel(new BorderLayout());
        banner.setBackground(INK);
        banner.setBorder(BorderFactory.createEmptyBorder(16, 22, 16, 22));
        banner.add(title);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Passenger", passengerPanel());
        tabs.addTab("Admin disruptions", adminPanel());
        window.add(banner, BorderLayout.NORTH);
        window.add(tabs, BorderLayout.CENTER);
        window.setMinimumSize(new Dimension(830, 580));
        window.setSize(1010, 680);
        window.setLocationByPlatform(true);
    }

    private JPanel passengerPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(15, 18, 15, 18));
        JButton search = new JButton("Search");
        JLabel searchLabel = new JLabel("Train number");
        searchLabel.setLabelFor(trainSearch);
        search.addActionListener(event -> search());
        trainSearch.addActionListener(event -> search());
        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        searchBar.add(searchLabel);
        searchBar.add(trainSearch);
        searchBar.add(search);
        searchBar.add(new JLabel("Try " + String.join("  ·  ", engine.trainNumbers())));

        trainHeading.setFont(trainHeading.getFont().deriveFont(Font.BOLD, 18f));
        JPanel trainInfo = new JPanel(new BorderLayout(0, 4));
        trainInfo.setBorder(BorderFactory.createEmptyBorder(5, 5, 3, 5));
        trainInfo.add(trainHeading, BorderLayout.NORTH);
        trainInfo.add(status, BorderLayout.CENTER);
        JPanel header = new JPanel(new BorderLayout());
        header.add(searchBar, BorderLayout.NORTH);
        header.add(trainInfo, BorderLayout.CENTER);
        panel.add(header, BorderLayout.NORTH);

        route.setRowHeight(31);
        route.setFillsViewportHeight(true);
        route.getTableHeader().setReorderingAllowed(false);
        route.getColumnModel().getColumn(0).setPreferredWidth(232);
        route.getColumnModel().getColumn(4).setCellRenderer(new DelayRenderer());
        JPanel routePanel = new JPanel(new BorderLayout(0, 6));
        routePanel.add(new JScrollPane(route), BorderLayout.CENTER);
        JPanel legend = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        legend.add(colorLabel("< 5 min", GREEN));
        legend.add(colorLabel("5–30 min", AMBER));
        legend.add(colorLabel("> 30 min", RED));
        routePanel.add(legend, BorderLayout.SOUTH);
        panel.add(routePanel, BorderLayout.CENTER);

        alertFeed.setEditable(false);
        alertFeed.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane alerts = new JScrollPane(alertFeed);
        alerts.setBorder(BorderFactory.createTitledBorder("Live delay alerts"));
        panel.add(alerts, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel adminPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(15, 18, 15, 18));
        JButton signIn = new JButton("Sign in");
        signIn.addActionListener(event -> signIn());
        password.addActionListener(event -> signIn());
        login.add(new JLabel("Username"));
        login.add(username);
        login.add(new JLabel("Password"));
        login.add(password);
        login.add(signIn);
        panel.add(login, BorderLayout.NORTH);
        panel.add(adminMessage, BorderLayout.SOUTH);

        sectionInput.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                          boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof TrackSection section) {
                    setText(section.sectionId() + "  ·  limit " + section.maxPermissibleSpeed() + " km/h");
                }
                return this;
            }
        });
        sectionInput.addActionListener(event -> loadConditions());
        apply.addActionListener(event -> applyDisruption());
        JButton signOut = new JButton("Sign out");
        signOut.addActionListener(event -> {
            authenticator.logout(adminSession);
            adminSession = null;
            showAdminState();
        });

        GridBagConstraints row = new GridBagConstraints();
        row.insets = new Insets(7, 8, 7, 8);
        row.anchor = GridBagConstraints.LINE_START;
        addAdminRow(row, 0, "Track section", sectionInput);
        addAdminRow(row, 1, "Congestion factor (1.0 clears)", congestion);
        addAdminRow(row, 2, "Speed restriction km/h (blank clears)", restriction);
        addAdminRow(row, 3, "Prediction accuracy", accuracy);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        buttons.add(apply);
        buttons.add(javax.swing.Box.createHorizontalStrut(10));
        buttons.add(signOut);
        row.gridy = 4;
        row.gridx = 1;
        adminTools.add(buttons, row);
        row.gridy = 5;
        row.weighty = 1;
        adminTools.add(new JLabel(), row);
        panel.add(adminTools, BorderLayout.CENTER);
        showAdminState();
        return panel;
    }

    private void addAdminRow(GridBagConstraints row, int index, String text, Component input) {
        row.gridy = index;
        row.gridx = 0;
        row.weightx = 0;
        adminTools.add(new JLabel(text), row);
        row.gridx = 1;
        row.weightx = 1;
        adminTools.add(input, row);
    }

    private void search() {
        displayedTrain = trainSearch.getText().strip();
        refreshRoute();
    }

    private void refreshRoute() {
        if (displayedTrain == null) {
            return;
        }
        TrainView train = engine.view(displayedTrain).orElse(null);
        if (train == null) {
            trainHeading.setText("Train not found");
            status.setText("Enter one of the listed train numbers.");
            routeModel.replace(new Object[0][0]);
            return;
        }
        trainHeading.setText(displayedTrain + "  ·  " + train.trainName());
        String lastFix = train.lastTelemetry() == null ? "Waiting for telemetry" : "Last fix " + TIME.format(train.lastTelemetry());
        status.setText(String.format(Locale.ROOT, "%s  ·  %.0f km/h  ·  %s",
                train.state().name().replace('_', ' '), train.speed(), lastFix));

        Map<StopKey, ETAForecast> predicted = new HashMap<>();
        if (train.update() != null) {
            for (ETAForecast forecast : train.update().forecasts()) {
                predicted.put(new StopKey(forecast.stationCode(), forecast.sta()), forecast);
            }
        }
        Object[][] rows = new Object[train.stops().size()][5];
        for (int i = 0; i < rows.length; i++) {
            StopView stop = train.stops().get(i);
            ETAForecast forecast = predicted.get(new StopKey(stop.stationCode(), stop.sta()));
            LocalDateTime arrival = stop.actualArrival();
            Double delay = null;
            if (arrival != null) {
                delay = Duration.between(stop.sta(), arrival).toMillis() / 60_000.0;
            } else if (forecast != null) {
                delay = forecast.delayMinutes();
            }
            rows[i] = new Object[] {stop.stationCode() + "  ·  " + stop.stationName(), formatTime(stop.sta()),
                    forecast == null ? "—" : formatTime(forecast.predictedEta()), formatTime(arrival), delay};
        }
        routeModel.replace(rows);
    }

    private void signIn() {
        char[] secret = password.getPassword();
        try {
            adminSession = authenticator.login(username.getText().strip(), secret).orElse(null);
            showAdminState();
            if (adminSession == null) {
                adminMessage.setText("Invalid username or password.");
            }
        } finally {
            Arrays.fill(secret, '\0');
            password.setText("");
        }
    }

    private void showAdminState() {
        login.setVisible(adminSession == null);
        adminTools.setVisible(adminSession != null);
        adminMessage.setText(" ");
        if (adminSession != null) {
            loadConditions();
            refreshAccuracy();
        }
    }

    private void loadConditions() {
        TrackSection section = (TrackSection) sectionInput.getSelectedItem();
        if (section != null) {
            TrackSection.Conditions conditions = section.conditions();
            congestion.setText(Double.toString(conditions.congestionFactor()));
            restriction.setText(Objects.toString(conditions.tempSpeedRestriction(), ""));
        }
    }

    private void applyDisruption() {
        TrackSection section = (TrackSection) sectionInput.getSelectedItem();
        AdminSession session = adminSession;
        double factor;
        Double speed;
        try {
            factor = Double.parseDouble(congestion.getText().strip());
            String speedText = restriction.getText().strip();
            speed = speedText.isEmpty() ? null : Double.valueOf(speedText);
        } catch (NumberFormatException error) {
            adminMessage.setText("Enter valid numbers for congestion and the optional speed restriction.");
            return;
        }
        apply.setEnabled(false);
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() {
                return disruptions.applyDisruption(session, section.sectionId(), factor, speed, simulator.now());
            }

            @Override
            protected void done() {
                try {
                    int affected = get();
                    if (session == adminSession) {
                        adminMessage.setText(String.format(Locale.ROOT,
                                "%s updated. Recalculated %d train(s).", section.sectionId(), affected));
                        loadConditions();
                    }
                } catch (ExecutionException error) {
                    if (session == adminSession) {
                        adminMessage.setText(error.getCause().getMessage());
                    }
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    adminMessage.setText("The update was interrupted.");
                } finally {
                    apply.setEnabled(true);
                }
            }
        }.execute();
    }

    private void refreshAccuracy() {
        if (adminSession == null) {
            return;
        }
        Accuracy result = disruptions.accuracy(adminSession);
        accuracy.setText(result.meanAbsoluteErrorMinutes().isPresent()
                ? String.format(Locale.ROOT, "MAE %.2f min  ·  %,d matched predictions",
                        result.meanAbsoluteErrorMinutes().getAsDouble(), result.matchedPredictions())
                : "MAE pending arrival observations");
    }

    private static JLabel colorLabel(String text, Color background) {
        JLabel label = new JLabel(text);
        label.setOpaque(true);
        label.setForeground(INK);
        label.setBackground(background);
        label.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        return label;
    }

    private static String formatTime(LocalDateTime time) {
        return time == null ? "—" : TIME.format(time);
    }

    private record StopKey(String code, LocalDateTime sta) {}

    private static final class RouteTableModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private static final String[] COLUMNS = {"Station", "STA (IST)", "ETA (IST)", "Actual (IST)", "Delay"};

        @SuppressWarnings("serial")
        private Object[][] rows = new Object[0][0];

        void replace(Object[][] rows) {
            this.rows = rows;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() { return rows.length; }

        @Override
        public int getColumnCount() { return COLUMNS.length; }

        @Override
        public String getColumnName(int column) { return COLUMNS[column]; }

        @Override
        public Object getValueAt(int row, int column) { return rows[row][column]; }
    }

    private static final class DelayRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, column);
            setForeground(INK);
            setBackground(table.getBackground());
            if (value instanceof Double delay) {
                setText(String.format(Locale.ROOT, "%+.1f min", delay));
                setBackground(delay < 5 ? GREEN : delay <= 30 ? AMBER : RED);
            } else {
                setText("—");
            }
            return this;
        }
    }
}
