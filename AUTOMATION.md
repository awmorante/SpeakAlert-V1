# SpeakAlert automation manifest

Create **automation.json** in the Drive folder selected in SpeakAlert. SpeakAlert checks it about every 15 minutes (Android may delay background work). Gemini can create or edit this file; SpeakAlert imports the complete task list and applies changes locally.

The file is a complete desired-state snapshot. Keep task IDs stable when editing a task. Removing a task stops that automation; reminders already created remain in SpeakAlert.

## Common task fields

- `id`: unique, stable task ID.
- `action`: action listed below.
- `intervalMinutes`: minimum 15. Used for recurring background actions; reminder create/update actions run again only when that task's JSON changes.
- `enabled`: optional, defaults to true.
- `name`: optional label shown in SpeakAlert.

## Reminder fields

- `triggerAt`: date/time in Unix epoch **milliseconds**.
- `title`: short label shown in the app.
- `text`: message spoken by SpeakAlert's own text-to-speech.
- `audioFile`: optional audio filename located beside automation.json in the same Drive folder. When supplied, SpeakAlert uses that file as the reminder audio.
- `recurrenceType`: `NONE`, `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`, or `CUSTOM`.
- `recurrence`: recurrence rule object (examples below).
- `missedPolicy`: `SKIP_TO_NEXT` or `FIRE_ON_RESUME`.
- `loopPlayback`: true/false; repeats playback until stopped.
- `followUpCheckMinutes`: 0 disables follow-up; a positive number schedules a follow-up check after the reminder fires.

## Actions

- `CREATE_REMINDER`: create a reminder. Requires `triggerAt` and either `text` or `audioFile`. Keep the task ID stable: editing this task updates its already-created reminder instead of creating duplicates.
- `UPDATE_REMINDER`: partially update an existing reminder. Requires `reminderId`; include only fields to change. Supports the reminder fields above.
- `DELETE_REMINDER`: cancel and delete a reminder. Requires `reminderId`.
- `COMPLETE_REMINDER`: mark a reminder completed and cancel its pending alarm. Requires `reminderId`.
- `BACKUP_ACTIVE_REMINDERS`: updates the private backup ZIP.
- `SET_REMINDER_SATISFIED`: silently marks a reminder satisfied. Requires `reminderId`.
- `CLEAR_REMINDER_SATISFIED`: clears that condition marker. Requires `reminderId`.

## Recurrence rule examples

The `recurrence` value is a JSON object:
- Daily: `{"endRule":{"type":"NEVER"},"missedPolicy":"SKIP_TO_NEXT"}`
- Weekly: `{"daysOfWeek":[1,3,5],"endRule":{"type":"NEVER"},"missedPolicy":"SKIP_TO_NEXT"}` (1=Monday ... 7=Sunday).
- Monthly: `{"variant":"DAY_OF_MONTH","daysOfMonth":[5,20],"endRule":{"type":"NEVER"},"missedPolicy":"SKIP_TO_NEXT"}`; or `"variant":"LAST_DAY"`.
- Yearly: `{"endRule":{"type":"NEVER"},"missedPolicy":"SKIP_TO_NEXT"}`.
- Custom: `{"interval":2,"unit":"WEEKS","endRule":{"type":"NEVER"},"missedPolicy":"SKIP_TO_NEXT"}`. Units: `MINUTES`, `HOURS`, `DAYS`, `WEEKS`, `MONTHS`, `YEARS`.

End rules:
- Never: `{"type":"NEVER"}`
- Until a date: `{"type":"UNTIL_DATE","endDateMillis":1799600400000}`
- After a number of occurrences: `{"type":"AFTER_OCCURRENCES","count":8}`

## Complete example

```json
{
  "version": 1,
  "tasks": [
    {
      "id": "daily-water",
      "name": "Tomar agua",
      "enabled": true,
      "intervalMinutes": 15,
      "action": "CREATE_REMINDER",
      "triggerAt": 1799600400000,
      "title": "Agua",
      "text": "Tomá un vaso de agua.",
      "recurrenceType": "DAILY",
      "recurrence": {
        "endRule": {"type": "NEVER"},
        "missedPolicy": "SKIP_TO_NEXT"
      },
      "loopPlayback": false,
      "followUpCheckMinutes": 0
    },
    {
      "id": "weekly-monday-friday",
      "name": "Recordatorio semanal",
      "enabled": true,
      "intervalMinutes": 15,
      "action": "CREATE_REMINDER",
      "triggerAt": 1799600400000,
      "title": "Preparar la semana",
      "text": "Revisá tus pendientes.",
      "recurrenceType": "WEEKLY",
      "recurrence": {
        "daysOfWeek": [1, 5],
        "endRule": {"type": "NEVER"},
        "missedPolicy": "SKIP_TO_NEXT"
      }
    }
  ]
}
```

Generate `triggerAt` from an ISO-8601 date/time with an explicit timezone, for example `2027-01-10T09:00:00-03:00`, and convert it to Unix milliseconds.

SpeakAlert uses its existing Android alarm, notification, audio and TTS path. The JSON does not run shell commands, Python, or arbitrary code.
