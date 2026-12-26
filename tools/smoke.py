"""Run the integrated arrival and defense suite from the staged candidate."""
import sys
import verify

if __name__ == "__main__":
    if len(sys.argv) != 1:
        raise SystemExit("Use tools/verify.py --candidate for the full client suite")
    sys.argv.extend(["--only", "opening"])
    sys.exit(verify.main())
