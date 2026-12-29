package app.carhome.launcher;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Best-effort parsing of text explicitly exposed by Maps notifications. */
final class NavigationParser {
    private static final Pattern TIME = Pattern.compile("(?i)\\b(?:\\d+\\s*(?:hr|hrs|hour|hours)\\s*)?\\d+\\s*(?:min|mins|minute|minutes)\\b|\\b\\d+\\s*(?:hr|hrs|hour|hours)\\b");
    private static final Pattern DIST = Pattern.compile("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:km|mi|miles|kilometres|kilometers|m|ft|feet|yards|yd)\\b");
    private static final Pattern TURN = Pattern.compile("(?i)\\b(?:turn (?:left|right|slight|sharp|around)|keep (?:left|right)|bear (?:left|right)|merge (?:left|right|onto|with)|take (?:the|a|exit)|continue (?:on|onto|straight)|head (?:north|south|east|west)|exit (?:at|toward)|roundabout|make a u.?turn|arriv(?:e|ing) at)\\b|उजवीकडे|डावीकडे|वळा|दाएं|बाएं|मुड़ें|मुड़िए");
    private static final Pattern LOCAL_TIME = Pattern.compile("\\p{Nd}+\\s*(?:मिनिटे|मिनिट|मिनट|तास|घंटे|घंटा)");
    private static final Pattern LOCAL_DIST = Pattern.compile("\\p{Nd}+(?:[.,]\\p{Nd}+)?\\s*(?:किलोमीटर|किमी|मीटर|मीटर)");
    private static final Pattern DEST = Pattern.compile("(?i)^(?:destination\\s*:|navigating to|directions to|on the way to)\\s*(.+)$");

    static final class State {
        final String eta, remaining, instruction, turnDistance, destination;
        State(String eta, String remaining, String instruction, String turnDistance, String destination) {
            this.eta = eta; this.remaining = remaining; this.instruction = instruction;
            this.turnDistance = turnDistance; this.destination = destination;
        }
        @Override public boolean equals(Object o) {
            if (!(o instanceof State)) return false;
            State s = (State) o;
            return eta.equals(s.eta) && remaining.equals(s.remaining) && instruction.equals(s.instruction)
                    && turnDistance.equals(s.turnDistance) && destination.equals(s.destination);
        }
        @Override public int hashCode() { return java.util.Objects.hash(eta, remaining, instruction, turnDistance, destination); }
    }

    private static String clean(String s) {
        if (s == null) return "";
        s = s.trim().replaceAll("\\s+", " ");
        return s.length() > 200 ? s.substring(0, 200) : s;
    }
    private static String match(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group().trim() : "";
    }

    /** category is Android's navigation category. Ongoing alone is insufficient to identify a route. */
    static State parse(boolean category, boolean ongoing, String... fields) {
        String eta = "", remaining = "", instruction = "", turnDistance = "", destination = "";
        boolean summary = false, turn = false;
        String separateDistance = "";
        for (String raw : fields) {
            String s = clean(raw);
            if (s.isEmpty()) continue;
            Matcher dest = DEST.matcher(s);
            if (dest.matches()) { if (destination.isEmpty()) destination = clean(dest.group(1)); continue; }
            String time = match(TIME, s);
            if (time.isEmpty()) time = match(LOCAL_TIME, s);
            boolean isTurn = TURN.matcher(s).find();
            String distance = match(DIST, s);
            if (distance.isEmpty()) distance = match(LOCAL_DIST, s);
            if (isTurn) {
                turn = true;
                if (instruction.isEmpty()) instruction = s;
                if (turnDistance.isEmpty()) turnDistance = distance;
            } else if (!time.isEmpty()) {
                summary |= !distance.isEmpty() || s.toLowerCase(Locale.ROOT).matches(".*\\b(?:eta|remaining|left|to go)\\b.*");
                if (eta.isEmpty()) eta = time;
                if (remaining.isEmpty()) remaining = distance;
            } else if (remaining.isEmpty() && !distance.isEmpty()
                    && s.toLowerCase(Locale.ROOT).matches(".*\\b(?:remaining|left|to go)\\b.*")) remaining = distance;
            else if (!distance.isEmpty() && (s.equals(distance) || s.equalsIgnoreCase("In " + distance))) separateDistance = distance;
        }
        if (!category && !(ongoing && (turn || summary))) return null;
        if (turn && turnDistance.isEmpty()) turnDistance = separateDistance;
        return new State(eta, remaining, instruction, turnDistance, destination);
    }
    private NavigationParser() {}
}
