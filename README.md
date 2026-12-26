# SpendFlow (Standalone Android App)

Offline-first Android expense tracker that automatically reads bank, UPI, and card debit SMS messages on your phone, categorizes them (Food, Petrol, Flights, Groceries, Shopping, Bills, etc.), and lets you filter by **Day, Month, Year, Custom Date Range, or All Time**.

## Build the APK from Your Phone (No PC Needed)

1. Create a new repository on GitHub (e.g. `spendflow-android`).
2. Unzip `SpendFlowAndroid.zip` on your phone and upload the files (including `.github/workflows/build-apk.yml`) to the repository.
3. Open the **Actions** tab in your GitHub repository — the **Build SpendFlow APK** workflow will run automatically.
4. Once it turns green, open the workflow run and download **SpendFlow-APK** under **Artifacts**.
5. Unzip the downloaded artifact and tap `app-debug.apk` to install it on your Android phone (allow "Install unknown apps" if prompted).
6. Open SpendFlow and tap **Allow SMS Access** to auto-sync your past and incoming bank/UPI debit messages.
