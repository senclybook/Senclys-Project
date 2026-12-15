# Malformed flight chart regression

These sources are test-only. Never inject them into a release JAR or start the
test on a user save.

- `GalaxyNbtAudit` is a standalone Java 21 probe. Compile it against the NeoForge
  dependency classpath and the Stellaris module. Running it without arguments
  asserts the original decoder's coercion; passing `--fixed` asserts rejection
  of a string, an integer and a compound while accepting a truly absent field
  and both zero and negative long values.
- `AuditR22ChartProbe` runs in an otherwise unused dedicated NeoForge instance.
  Add only the compiled probe classes to a temporary copy of the test module
  JAR. With the locked external Stellaris dependency, start a **new** world with
  `-Dsencly.auditR22Chart=true`. Do not run it with any probe that initializes
  a valid chart in the same world. This probe refuses to replace any existing
  flight chart. Expect `AUDIT_R22_CHART_PASS` and no
  `AUDIT_R22_CHART_FAIL`. Cleanly stop the server, then confirm
  `<temporary world>/data/sencly_stellaris.dat` retains the SHA-256 printed
  in `AUDIT_R22_CHART_DISK_BEFORE`.
- Run the regular healthy dedicated regression separately. The chart failure
  case tests the registered recovery command with a staged mounted pilot; it
  does not test client rendering, real input or recovering an unmounted pilot.
