## 1. Catalogue
- [x] 1.1 Classify every dashboard endpoint (action, existing tool, link, excluded) with a failing coverage test first
- [x] 1.2 Add `DashboardActions` and the read, change and link tools; verify that identity never comes from arguments

## 2. Reads
- [x] 2.1 Contacts, campaigns, templates, schedules, catalogue, orders, surveys, documents, notes, Instagram, usage and plan; verify limits and untrusted marking

## 3. Changes
- [x] 3.1 `DASHBOARD_ACTION` proposals: exact summary, fingerprint, single run, typed name for the two largest deletions
- [x] 3.2 Conversations and contacts: reply, media, labels, memory, opt-out, delivered, reset, delete
- [ ] 3.3 Campaigns, schedules and templates
- [ ] 3.4 Catalogue, orders, preorders, surveys, documents and notes
- [ ] 3.5 Hours, cutoff, reminders, referrals, calls, website, relay, avatar and assistant create / delete
- [ ] 3.6 Instagram posts: create, edit, schedule, cancel, publish, delete

## 4. Files
- [ ] 4.1 Owner photos and documents: limits, one-hour life, one thread only

## 5. Checks
- [ ] 5.1 Two accounts on one manager number, for every action: foreign and sibling identifiers are refused
  - [x] Part A tests for the 35 actions, including foreign and sibling targets, and concurrent owners on one manager number
- [ ] 5.2 Customer agents, wakes and background tasks have none of the tools
  - [x] Part A tests for CHAT-only discovery and dispatch, including customer, task and wake exclusions
- [ ] 5.3 Update CLAUDE.md and the owner guide in every language
- [ ] 5.4 Full test suites, including real PostgreSQL
- [ ] 5.5 Real-phone test after deployment
