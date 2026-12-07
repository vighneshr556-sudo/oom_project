import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.text.JTextComponent;

public final class Capture {
    static JFrame window;
    static File output;
    static <T extends Component> List<T> find(Container parent, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child)) result.add(type.cast(child));
            if (child instanceof Container group) result.addAll(find(group, type));
        }
        return result;
    }
    static void ui(Runnable task) throws Exception { SwingUtilities.invokeAndWait(task); }
    static void click(String text) {
        find(window, JButton.class).stream().filter(b -> b.isShowing() && text.equals(b.getText()))
            .findFirst().orElseThrow().doClick(0);
    }
    static void search(String number) {
        find(window, JTextField.class).stream().filter(Component::isShowing).findFirst().orElseThrow().setText(number);
        click("Search");
    }
    static void capture(String name) throws Exception {
        Thread.sleep(350);
        Rectangle[] bounds = new Rectangle[1];
        ui(() -> { window.toFront(); bounds[0] = window.getBounds(); });
        Thread.sleep(150);
        BufferedImage image = new Robot(window.getGraphicsConfiguration().getDevice()).createScreenCapture(bounds[0]);
        ImageIO.write(image, "png", new File(output, name + ".png"));
        System.out.println("Captured " + name);
    }
    static void waitLabel(Predicate<String> condition, int seconds) throws Exception {
        for (int i=0; i<seconds*5; ++i) {
            boolean[] found = {false};
            ui(() -> found[0] = find(window, JLabel.class).stream().filter(Component::isShowing)
                .map(JLabel::getText).anyMatch(condition));
            if (found[0]) return;
            Thread.sleep(200);
        }
        throw new IllegalStateException("Expected visible dashboard state did not appear.");
    }
    static void setByLabel(String label, String value) {
        JLabel target = find(window, JLabel.class).stream().filter(l -> label.equals(l.getText())).findFirst().orElseThrow();
        Component[] children = target.getParent().getComponents();
        for (int i=0; i<children.length-1; ++i) {
            if (children[i] == target && children[i+1] instanceof JTextComponent field) {
                field.setText(value);
                return;
            }
        }
        throw new IllegalStateException(label);
    }
    static void tabs(int tab) { find(window,JTabbedPane.class).get(0).setSelectedIndex(tab); }
    public static void main(String[] args) throws Exception {
        output = new File(args[0]);
        output.mkdirs();
        Main.main(new String[0]);
        ui(() -> {
            for (Frame candidate : Frame.getFrames()) {
                if (candidate instanceof JFrame frame && frame.getTitle().equals("Coaching Train ETA")) window = frame;
            }
            window.setLocationRelativeTo(null);
            window.setAlwaysOnTop(true);
        });
        try {
            waitLabel(s -> s.startsWith("DELAYED"), 20);
            capture("01_Passenger_Forecast");
            ui(() -> search("99999"));
            waitLabel("Train not found"::equals, 3);
            capture("02_Unknown_Train");
            ui(() -> tabs(1));
            capture("03_Admin_Sign_In");
            ui(() -> {
                find(window,JPasswordField.class).get(0).setText(System.getenv("COACHING_ADMIN_PASSWORD"));
                click("Sign in");
            });
            ui(() -> {
                find(window,JComboBox.class).get(0).setSelectedIndex(2);
                setByLabel("Congestion factor (1.0 clears)", "abc");
                click("Apply disruption");
            });
            waitLabel(s -> s.startsWith("Enter valid numbers"), 4);
            capture("04_Invalid_Disruption");
            ui(() -> {
                setByLabel("Congestion factor (1.0 clears)", "1.4");
                setByLabel("Speed restriction km/h (blank clears)", "65");
                click("Apply disruption");
            });
            waitLabel(s -> s.contains("Recalculated 3 train"), 5);
            capture("05_Applied_Disruption");
            ui(() -> { tabs(0); search("12027"); });
            capture("06_Updated_ETA");
            ui(() -> search("12609"));
            waitLabel(s -> s.startsWith("DEAD RECKONING"), 40);
            capture("07_Dead_Reckoning");
            ui(() -> tabs(1));
            waitLabel(s -> s.contains("matched predictions"), 25);
            capture("08_Prediction_Accuracy");
            ui(() -> { tabs(0); search("12027"); });
            waitLabel(s -> s.startsWith("COMPLETED"), 160);
            capture("09_Completed_Route");
        } finally {
            ui(window::dispose);
        }
    }
}
