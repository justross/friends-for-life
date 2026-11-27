package net.arcana.friendsforlife;


import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class TaskScheduler {

    private static final List<Task> TASKS = new ArrayList<>();

    public static void register() {

    }

    public static void schedule(Runnable action, int ticks) {
        TASKS.add(new Task(ticks, action));
    }

    public static void tick() {
        // Take the due tasks out before running them: a task can schedule more tasks (itself, or through events it
        // triggers, e.g. a summoned pet joining the level), and changing tasks while iterating it would throw.
        // Tasks scheduled while these run start counting down on the next tick.
        List<Task> due = new ArrayList<>();
        Iterator<Task> it = TASKS.iterator();
        while (it.hasNext()) {
            Task t = it.next();
            t.ticks--;
            if (t.ticks <= 0) {
                due.add(t);
                it.remove();
            }
        }
        for (Task t : due) {
            t.action.run();
        }
    }

    private static class Task {
        int ticks;
        Runnable action;

        Task(int ticks, Runnable action) {
            this.ticks = ticks;
            this.action = action;
        }
    }
}
