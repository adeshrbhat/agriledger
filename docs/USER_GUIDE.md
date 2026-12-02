# Using AgriLedger

For finance, inventory, plantation operations and downloads, see the [plantation workflow guide](PLANTATION_WORKFLOWS.md).

## First setup

1. Sign in as the owner. Update the farm name and location in **Settings**.
2. Add a worker with a start date and an hourly rate.
3. Create a work category under **Tasks & rates**. Leave its default rate blank if it should inherit the worker's rate. To set a worker-specific rate, choose **Employee rate**, then choose the worker, task and effective date.

Open a worker's name and choose **Edit** to update their details. Choose **Remove employee** from the list or profile to remove the worker from active lists. Their attendance and financial history remain available. To bring them back, choose **Status → Removed** and select **Restore employee**.

## Record work

1. Open **Attendance** → **Quick attendance**.
2. Choose the worker, task, date, start time, end time and unpaid break in minutes.
3. Owners can choose **Preview wages** before **Save session**. Use **Add to batch** for several shifts, then **Save batch**. A conflict rolls back the whole batch.
4. Use **Clock-in** for live work. The session stays open until someone clocks out. Use **Status** for explicit absence, half-day or leave.

Daily, weekly and monthly views show work recorded for the selected period. Owners can choose **Edit attendance** in **Work sessions** to correct the date, task, times, break or notes. Enter a reason and save. A supervisor can record work and attendance. Financial reports, payments and rate changes require owner access.

### Offline attendance

Open Attendance while connected and signed in to load your worker and task lists. If the device loses its connection, use **Save offline draft** for a completed session. Drafts are stored on that browser and appear under **Pending attendance drafts**. Keep this page open or sign in again when the connection returns. The app retries queued drafts and displays any conflicts. Review the error, discard the local draft if it is incorrect, and enter a corrected session. An offline draft earns wages only after the server accepts it. Live clock-in, clock-out and payments require a connection.

## Record a payment

1. Choose **Payments**, a worker and the date the money changed hands.
2. Enter an amount and payment method. Check the current and remaining balances. If the preview shows an advance, check the confirmation for that amount.
3. Save and print the receipt if needed. To fix a recorded payment, open **Payment history → Edit payment**, enter the corrected details and a reason, and save. The original receipt shows **Corrected** and displays the replacement receipt number. Use **Reverse** to cancel a payment entry without making a replacement.
4. See all activity in **Financial ledger**. Use **Download statement** for a CSV. To carry a notebook balance into AgriLedger, add one dated **Opening balance** before logging new activity.

Change language or appearance from **Settings**. The date display uses day-month-year and amounts use Indian grouping. Use the sign-out button on shared devices.
