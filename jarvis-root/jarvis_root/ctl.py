"""Output for jarvisctl status and jarvisctl events."""
import json
import sys

from . import client, events


def main():
    try:
        if sys.argv[1] == "status":
            print(client.call("system_status"))
            print("root tools: running")
            return
        limit = int(sys.argv[2])
        found = events.recent(limit)
        try:
            found += json.loads(client.call("sentinel_events", limit=limit))
        except (OSError, client.ToolError) as e:
            print(f"(only this side's events: {e})")
        for e in sorted(found, key=lambda e: e["ts"])[-limit:]:
            print(e["ts"][:19], e["kind"], e["msg"])
    except (OSError, client.ToolError) as e:
        sys.exit(f"root tools: {e}")


if __name__ == "__main__":
    main()
