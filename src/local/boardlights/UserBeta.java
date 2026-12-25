package local.boardlights;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A hand sequence a climber wrote for a problem, shown in place of the one the app works out.
 * A step is a hand going to a hold. Kept as text, one word a step: the hand (L or R) and the
 * hold, as in "LF5 RG8 LG8" (on the mixed wall "L2017:F5 ...").
 */
final class UserBeta {
    static final int MAX_STEPS = 60, MAX_NOTE = 120;

    /** What a hold is called in the words under the board. */
    interface Namer {
        String name(String token);
    }

    final List<String> tokens = new ArrayList<>();
    final List<Integer> hands = new ArrayList<>();      // 0 left, 1 right
    String note = "";

    int size() {
        return tokens.size();
    }

    UserBeta copy() {
        UserBeta b = new UserBeta();
        b.tokens.addAll(tokens);
        b.hands.addAll(hands);
        b.note = note;
        return b;
    }

    void add(String token, int hand) {
        tokens.add(token);
        hands.add(hand == 1 ? 1 : 0);
    }

    void removeLast() {
        if (tokens.isEmpty()) return;
        tokens.remove(tokens.size() - 1);
        hands.remove(hands.size() - 1);
    }

    /** The other hand of the last step. */
    void flipLast() {
        if (!hands.isEmpty()) hands.set(hands.size() - 1, 1 - hands.get(hands.size() - 1));
    }

    /** The hand a new step gets: not the one that moved last. */
    int nextHand() {
        return hands.isEmpty() ? 0 : 1 - hands.get(hands.size() - 1);
    }

    String text() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) sb.append(' ');
            sb.append(hands.get(i) == 0 ? 'L' : 'R').append(tokens.get(i));
        }
        return sb.toString();
    }

    /** From the saved text; words that make no sense are left out. */
    static UserBeta parse(String steps, String note) {
        UserBeta b = new UserBeta();
        b.note = cleanNote(note);
        if (steps == null) return b;
        for (String w : steps.trim().split(" +")) {
            if (w.length() < 3 || b.size() >= MAX_STEPS) continue;
            char h = w.charAt(0);
            if (h != 'L' && h != 'R') continue;
            b.add(w.substring(1), h == 'L' ? 0 : 1);
        }
        return b;
    }

    /** One line, no tabs, not too long. */
    static String cleanNote(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            sb.append(c < 32 || c == 127 ? ' ' : c);
        }
        String t = sb.toString().trim().replaceAll(" {2,}", " ");
        if (t.length() > MAX_NOTE) {
            int cut = MAX_NOTE;
            if (Character.isHighSurrogate(t.charAt(cut - 1))) cut--;       // not half an emoji
            t = t.substring(0, cut).trim();
        }
        return t;
    }

    /** Whether every step is on one of these holds (the problem's holds for the hands). */
    boolean fits(Collection<String> holds) {
        for (String t : tokens) if (!holds.contains(t)) return false;
        return true;
    }

    /** The first one or two steps put the hands on the starting holds: they aren't counted as moves. */
    boolean isStart(int i, Collection<String> start) {
        if (i < 0 || i > 1 || i >= tokens.size() || !start.contains(tokens.get(i))) return false;
        return i == 0 || (isStart(0, start) && !hands.get(1).equals(hands.get(0)));
    }

    /** The sequence as it is shown: a line of words for each step and what is written on the holds. */
    static final class Shown {
        final List<String> token = new ArrayList<>(), other = new ArrayList<>(), text = new ArrayList<>();
        final List<Integer> hand = new ArrayList<>();       // 0 left, 1 right
        final Map<String, String> labels = new LinkedHashMap<>();
        int count;      // moves, the start not counted
        int starts;     // the first steps that only put the hands on the starting holds
    }

    Shown show(Collection<String> start, Namer names) {
        Shown s = new Shown();
        String[] at = new String[2];
        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);
            int hand = hands.get(i);
            String other = at[1 - hand], lab = hand == 0 ? "L" : "R", words = hand == 0 ? "left hand" : "right hand";
            String had = s.labels.get(t);
            s.hand.add(hand);
            if (isStart(i, start)) {
                s.starts++;
                s.text.add("Start \u00B7 " + words + " on " + names.name(t));
                s.labels.put(t, had == null ? lab : "LR");
            } else {
                s.count++;
                lab = s.count + lab;
                s.text.add("Move " + s.count + " \u00B7 " + words + (t.equals(other) ? " joins on " : " to ") + names.name(t));
                s.labels.put(t, had == null ? lab : had + "+" + lab);
            }
            s.token.add(t);
            s.other.add(other);
            at[hand] = t;
        }
        return s;
    }
}
