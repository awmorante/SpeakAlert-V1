# SpeakAlert automation manifest

Create a file named **automation.json** in a folder selected inside SpeakAlert.
The app checks that folder periodically (WorkManager, about every 15 minutes; Android may delay it).

The JSON file is a complete desired-state snapshot: importing a new file replaces the previous task list.
Keep task IDs stable when editing tasks. Removing a task stops its automation; reminders already created remain in SpeakAlert.

Supported version: 1

Every task needs:
- `id`: unique stable ID
- `action`: supported action
- `intervalMinutes`: check interval, minimum 15
- `enabled`: optional, defaults to true
- `name`: optional display name

Supported actions:
- `BACKUP_ACTIVE_REMINDERS`: updates the private backup ZIP.
- `SET_REMINDER_SATISFIED`: silently marks a reminder satisfied (requires `reminderId`).
- `CLEAR_REMINDER_SATISFIED`: clears that marker (requires `reminderId`).
- `CREATE_REMINDER`: creates a normal SpeakAlert reminder and schedules its alarm. Requires `triggerAt` (Unix epoch milliseconds) and `text`; optional `title`. It is idempotent for the same task ID and triggerAt, so repeated syncs won't create duplicates.

Example:
```json
{
  "version": 1,
  "tasks": [
    {
      "id": "backup",
      "name": "Backup",
      "enabled": true,
      "intervalMinutes": 120,
      "action": "BACKUP_ACTIVE_REMINDERS"
    },
    {
      "id": "turno-medico-2027-01-10",
      "name": "Recordatorio de turno",
      "enabled": true,
      "intervalMinutes": 15,
      "action": "CREATE_REMINDER",
      "triggerAt": 1799600400000,
      "title": "Turno",
      "text": "Tenés un turno. Prepará lo necesario."
    }
  ]
}
```

`triggerAt` is milliseconds since 1970-01-01T00:00:00Z. Generate it from an ISO-8601 date/time with an explicit timezone (for example, `2027-01-10T09:00:00-03:00`).
The app uses its existing Android alarm/TTS/notification path; no separate MP3 is needed.
Only supported actions are executed. The JSON cannot run shell commands, Python, or arbitrary code.
