package mod;

public final class AgentBootTest {
    public static void main(String[] args) throws Exception {
        if (Agent.instrumentation == null) throw new AssertionError("Java agent not initialized");
        if (Agent.instrumentation.getAllLoadedClasses().length == 0) throw new AssertionError("Instrumentation unavailable");
        System.out.println("PASS javaagent startup with Java " + System.getProperty("java.version"));
        System.exit(0);
    }
}
