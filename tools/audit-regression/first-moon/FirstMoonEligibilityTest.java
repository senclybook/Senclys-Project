package plan.sencly.stellaris;

import java.nio.file.Files;

public final class FirstMoonEligibilityTest {
    public static void main(String[] args) throws Exception {
        var scratch=Files.createTempDirectory("first-moon-test");
        var fresh=Files.createDirectory(scratch.resolve("fresh"));
        check(!FirstMoonEligibility.isArmed(fresh));
        check(!FirstMoonEligibility.consume(fresh));
        check(FirstMoonEligibility.armNewWorld(fresh));
        check(FirstMoonEligibility.isArmed(fresh));
        check(!FirstMoonEligibility.armNewWorld(fresh));
        Files.writeString(fresh.resolve("level.dat"),"simulated first vanilla save");
        check(FirstMoonEligibility.consume(fresh));
        check(!FirstMoonEligibility.consume(fresh));
        check(!FirstMoonEligibility.isArmed(fresh));
        var old=Files.createDirectory(scratch.resolve("old"));
        Files.writeString(old.resolve("level.dat_old"),"simulated legacy backup");
        check(!FirstMoonEligibility.armNewWorld(old));
        check(!FirstMoonEligibility.consume(old));
        var malformed=Files.createDirectory(scratch.resolve("malformed"));
        Files.writeString(malformed.resolve("sencly-first-moon-v1"),"bad");
        check(!FirstMoonEligibility.armNewWorld(malformed));
        check(!FirstMoonEligibility.consume(malformed));
        System.out.println("AUDIT_FIRST_MOON_STATE_PASS absent/legacy/corrupt cannot claim; fresh claim persists exactly once");
    }
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("unexpected first-Moon eligibility");
    }
}
