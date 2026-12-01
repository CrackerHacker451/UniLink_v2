# App experience update

Device acceptance checks: navigate Home > Chat > New chat > Search; verify selected navigation item and Back behavior; rotate and restore the selected tab; open an empty feed and confirm no fictional posts; disconnect networking and confirm previously loaded student results remain visible; test blocked-user chat filtering; open NewtonAI with a prefilled prompt and test repeat sends and failure feedback; confirm optional and mandatory update prompts; test last list items around the dock on small displays.

No Firestore rules changes. Club membership removal remains in separate PR #8. Android CI and device testing are required. The AI service still has a client-embedded credential and placeholder proof data: rotate the credential and move provider authentication to a server before production. This update removes misleading verification claims from the main AI sheet but does not replace the underlying provider integration.
