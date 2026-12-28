# SpeakAlert automation manifest

Create a file named **automation.json** in a folder selected inside SpeakAlert.
The app checks that folder periodically (WorkManager, about every 15 minutes; Android may delay it).

The JSON file is a complete desired-state snapshot: importing a new file replaces the previous task list.
Keep task IDs stable when editing tasks. Remove a task from the array to remove it from the active configuration.

Supported version: 1

Supported actions:
- BACKUP_ACTIVE_REMINDERS: creates/updates the private app backup ZIP.
- SET_REMINDER_SATISFIED: silently marks a reminder as satisfied (requires reminderId).
- CLEAR_REMINDER_SATISFIED: removes that satisfied marker (requires reminderId).

Every task requires id, action, intervalMinutes (minimum 15), and optional name/enabled.
Reminder actions require a positive reminderId.

Example:
```json
{
  "version": 1,
  "tasks": [
    {
      "id": "daily-backup",
      "name": "Copia de recordatorios",
      "enabled": true,
      "intervalMinutes": 120,
      "action": "BACKUP_ACTIVE_REMINDERS"
    }
  ]
}
```

The app never executes shell commands or arbitrary code from this file.
