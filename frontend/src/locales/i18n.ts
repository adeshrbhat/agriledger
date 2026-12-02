import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'

const kn = {
  'Overview':'ಅವಲೋಕನ', 'Employees':'ಕಾರ್ಮಿಕರು', 'Attendance':'ಹಾಜರಾತಿ', 'Tasks & rates':'ಕೆಲಸ ಮತ್ತು ದರಗಳು',
  'Payments':'ಪಾವತಿಗಳು','Financial ledger':'ಹಣಕಾಸು ಲೆಕ್ಕ','Reports':'ವರದಿಗಳು','Audit log':'ಲೆಕ್ಕಪರಿಶೋಧನೆ',
  'Settings':'ಸೆಟ್ಟಿಂಗ್‌ಗಳು','Sign out':'ನಿರ್ಗಮಿಸಿ','Sign in':'ಪ್ರವೇಶಿಸಿ','Username':'ಬಳಕೆದಾರ ಹೆಸರು','Password':'ಗುಪ್ತಪದ',
  'Show password':'ಗುಪ್ತಪದ ತೋರಿಸಿ','Hide password':'ಗುಪ್ತಪದ ಮರೆಮಾಡಿ','Language':'ಭಾಷೆ','Owner':'ಮಾಲೀಕರು',
  'Supervisor':'ಮೇಲ್ವಿಚಾರಕರು','Good to see you':'ಸ್ವಾಗತ','Farm overview':'ಜಮೀನಿನ ಅವಲೋಕನ',
  'Quick attendance':'ತ್ವರಿತ ಹಾಜರಾತಿ','Record payment':'ಪಾವತಿ ದಾಖಲಿಸಿ','Active employees':'ಸಕ್ರಿಯ ಕಾರ್ಮಿಕರು',
  'Present today':'ಇಂದು ಹಾಜರು','Absent today':'ಇಂದು ಗೈರು','Open sessions':'ಚಾಲ್ತಿಯಲ್ಲಿರುವ ಕೆಲಸ',
  'Hours today':'ಇಂದಿನ ಕೆಲಸದ ಸಮಯ','Earned today':'ಇಂದಿನ ಗಳಿಕೆ','Labour cost this month':'ಈ ತಿಂಗಳ ಕಾರ್ಮಿಕ ವೆಚ್ಚ',
  'Paid this month':'ಈ ತಿಂಗಳ ಪಾವತಿ','Outstanding wages':'ಬಾಕಿ ಕೂಲಿ','Advance balances':'ಮುಂಗಡ ಬಾಕಿ',
  'Labour expenses':'ಕಾರ್ಮಿಕ ವೆಚ್ಚ','Last 7 days':'ಕಳೆದ 7 ದಿನಗಳು','Task expenditure':'ಕೆಲಸದ ವೆಚ್ಚ',
  'Recent attendance':'ಇತ್ತೀಚಿನ ಹಾಜರಾತಿ','Recent payments':'ಇತ್ತೀಚಿನ ಪಾವತಿಗಳು','Wages earned':'ಗಳಿಸಿದ ಕೂಲಿ',
  'Name':'ಹೆಸರು','Employee':'ಕಾರ್ಮಿಕ','Task':'ಕೆಲಸ','Date':'ದಿನಾಂಕ','Start time':'ಆರಂಭದ ಸಮಯ','End time':'ಅಂತ್ಯದ ಸಮಯ',
  'Unpaid break (minutes)':'ವಿರಾಮ (ನಿಮಿಷಗಳು)','Working time':'ಕೆಲಸದ ಸಮಯ','Notes':'ಟಿಪ್ಪಣಿ','Save':'ಉಳಿಸಿ',
  'Saving…':'ಉಳಿಸಲಾಗುತ್ತಿದೆ…','Cancel':'ರದ್ದು ಮಾಡಿ','Edit':'ತಿದ್ದಿ','Add employee':'ಕಾರ್ಮಿಕರನ್ನು ಸೇರಿಸಿ',
  'Employee code':'ಕಾರ್ಮಿಕರ ಸಂಕೇತ','Mobile number':'ಮೊಬೈಲ್ ಸಂಖ್ಯೆ','Address':'ವಿಳಾಸ','Joining date':'ಸೇರಿದ ದಿನಾಂಕ',
  'Default hourly rate':'ಪೂರ್ವನಿಯೋಜಿತ ಗಂಟೆಯ ದರ','Active':'ಸಕ್ರಿಯ','Inactive':'ನಿಷ್ಕ್ರಿಯ','All employees':'ಎಲ್ಲಾ ಕಾರ್ಮಿಕರು',
  'Search by name or code':'ಹೆಸರು ಅಥವಾ ಸಂಕೇತ ಹುಡುಕಿ','Choose employee':'ಕಾರ್ಮಿಕರನ್ನು ಆಯ್ಕೆಮಾಡಿ','Choose task':'ಕೆಲಸವನ್ನು ಆಯ್ಕೆಮಾಡಿ',
  'All statuses':'ಎಲ್ಲಾ ಸ್ಥಿತಿಗಳು','Status':'ಸ್ಥಿತಿ','PRESENT':'ಹಾಜರು','ABSENT':'ಗೈರು','HALF_DAY':'ಅರ್ಧ ದಿನ','LEAVE':'ರಜೆ',
  'Manual entry':'ಹಸ್ತಚಾಲಿತ ನಮೂದು','Clock in':'ಕೆಲಸ ಆರಂಭಿಸಿ','Clock out':'ಕೆಲಸ ಮುಗಿಸಿ','Clock-in':'ಕೆಲಸ ಆರಂಭ',
  'Open':'ಚಾಲ್ತಿಯಲ್ಲಿದೆ','Correction':'ತಿದ್ದುಪಡಿ','Reason':'ಕಾರಣ','Save session':'ಕೆಲಸದ ಅವಧಿ ಉಳಿಸಿ',
  'Amount':'ಮೊತ್ತ','Payment date':'ಪಾವತಿ ದಿನಾಂಕ','Method':'ವಿಧಾನ','CASH':'ನಗದು','UPI':'ಯುಪಿಐ','BANK_TRANSFER':'ಬ್ಯಾಂಕ್ ವರ್ಗಾವಣೆ',
  'Reference':'ಉಲ್ಲೇಖ','Payment history':'ಪಾವತಿ ಇತಿಹಾಸ','Receipt':'ರಸೀದಿ','Reverse':'ಹಿಂತಿರುಗಿಸಿ','Reversed':'ಹಿಂತಿರುಗಿಸಲಾಗಿದೆ',
  'Total paid':'ಒಟ್ಟು ಪಾವತಿ','Current balance':'ಪ್ರಸ್ತುತ ಬಾಕಿ','Remaining balance':'ಉಳಿದ ಬಾಕಿ','Available for this date':'ಈ ದಿನಕ್ಕೆ ಲಭ್ಯ',
  'Confirm advance':'ಮುಂಗಡವನ್ನು ದೃಢೀಕರಿಸಿ','Advance':'ಮುಂಗಡ','WAGE':'ಕೂಲಿ','PAYMENT':'ಪಾವತಿ','REVERSAL':'ಹಿಂತಿರುಗಿಸಿದ ಪಾವತಿ',
  'OPENING':'ಆರಂಭಿಕ ಬಾಕಿ','ADJUSTMENT':'ಸರಿಹೊಂದಿಕೆ','CORRECTION':'ತಿದ್ದುಪಡಿ','Type':'ವಿಧ','Running balance':'ಚಾಲ್ತಿ ಬಾಕಿ',
  'Effective date':'ಅನ್ವಯ ದಿನಾಂಕ','Hourly rate':'ಗಂಟೆಯ ದರ','Add task':'ಕೆಲಸ ಸೇರಿಸಿ','Kannada name':'ಕನ್ನಡ ಹೆಸರು',
  'Description':'ವಿವರಣೆ','Rate history':'ದರ ಇತಿಹಾಸ','Save rate':'ದರ ಉಳಿಸಿ','Employee default':'ಕಾರ್ಮಿಕರ ಮೂಲ ದರ',
  'All':'ಎಲ್ಲಾ','From':'ಪ್ರಾರಂಭ','To':'ಅಂತ್ಯ','Download CSV':'CSV ಡೌನ್‌ಲೋಡ್ ಮಾಡಿ','Download statement':'ಲೆಕ್ಕಪತ್ರ ಡೌನ್‌ಲೋಡ್ ಮಾಡಿ',
  'Loading…':'ಲೋಡ್ ಆಗುತ್ತಿದೆ…','No records found.':'ಯಾವುದೇ ದಾಖಲೆಗಳಿಲ್ಲ.','Previous':'ಹಿಂದಿನ','Next':'ಮುಂದಿನ',
  'Saved':'ಉಳಿಸಲಾಗಿದೆ','Farm name':'ಜಮೀನಿನ ಹೆಸರು','Location':'ಸ್ಥಳ','Time zone':'ಸಮಯ ವಲಯ','Currency':'ಕರೆನ್ಸಿ',
  'Appearance':'ನೋಟ','Light':'ಬೆಳಕು','Dark':'ಕತ್ತಲೆ','View ledger':'ಲೆಕ್ಕ ನೋಡಿ','Required':'ಅಗತ್ಯ',
  'Invalid username or password.':'ಬಳಕೆದಾರ ಹೆಸರು ಅಥವಾ ಗುಪ್ತಪದ ತಪ್ಪಾಗಿದೆ.','Request failed.':'ವಿನಂತಿ ವಿಫಲವಾಗಿದೆ.',
  'Enter a valid amount.':'ಸರಿಯಾದ ಮೊತ್ತವನ್ನು ನಮೂದಿಸಿ.','Ready to work':'ಕೆಲಸಕ್ಕೆ ಸಿದ್ಧ',
  'FULL':'ಪೂರ್ಣ','PARTIAL':'ಭಾಗಶಃ','ADVANCE':'ಮುಂಗಡ','Daily':'ದಿನನಿತ್ಯ','Weekly':'ವಾರದ','Monthly':'ತಿಂಗಳ',
  'Today':'ಇಂದು','present':'ಹಾಜರು','Preview wages':'ಕೂಲಿ ಪರಿಶೀಲಿಸಿ','Override hourly rate':'ಗಂಟೆಯ ದರ ಬದಲಿಸಿ',
  'Add to batch':'ಪಟ್ಟಿಗೆ ಸೇರಿಸಿ','Attendance batch':'ಹಾಜರಾತಿ ಪಟ್ಟಿ','Save batch':'ಪಟ್ಟಿ ಉಳಿಸಿ','Remove':'ತೆಗೆದುಹಾಕಿ',
  'Employee details':'ಕಾರ್ಮಿಕರ ವಿವರ','Work summary':'ಕೆಲಸದ ಸಾರಾಂಶ','Working days':'ಕೆಲಸದ ದಿನಗಳು','Work sessions':'ಕೆಲಸದ ಅವಧಿಗಳು',
  'Print receipt':'ರಸೀದಿ ಮುದ್ರಿಸಿ','Reverse payment':'ಪಾವತಿ ಹಿಂತಿರುಗಿಸಿ','Adjustment':'ಸರಿಹೊಂದಿಕೆ','Employee statement':'ಕಾರ್ಮಿಕರ ಲೆಕ್ಕಪತ್ರ',
  'Outstanding balances':'ಬಾಕಿ ಮೊತ್ತಗಳು','Daily attendance':'ದಿನದ ಹಾಜರಾತಿ','Farm reports':'ಜಮೀನಿನ ವರದಿಗಳು',
  'View attendance':'ಹಾಜರಾತಿ ನೋಡಿ','Farm workspace':'ಜಮೀನಿನ ಕಾರ್ಯಕ್ಷೇತ್ರ','Main navigation':'ಮುಖ್ಯ ಮಾರ್ಗದರ್ಶನ',
  'Toggle navigation':'ಮಾರ್ಗದರ್ಶನ ತೆರೆ / ಮುಚ್ಚಿ','Refresh balance':'ಬಾಕಿ ಮರುಪರಿಶೀಲಿಸಿ','Farm details':'ಜಮೀನಿನ ವಿವರಗಳು',
  'Approve advance':'ಮುಂಗಡ ಅನುಮೋದಿಸಿ','Manage your farm workforce, wages and payments.':'ಜಮೀನಿನ ಕಾರ್ಮಿಕರು, ಕೂಲಿ ಮತ್ತು ಪಾವತಿಗಳನ್ನು ನಿರ್ವಹಿಸಿ.',
  'Confirm the advance amount using the latest available balance.':'ಇತ್ತೀಚಿನ ಲಭ್ಯ ಬಾಕಿಯ ಆಧಾರದಲ್ಲಿ ಮುಂಗಡವನ್ನು ದೃಢೀಕರಿಸಿ.',
  'Print report':'ವರದಿ ಮುದ್ರಿಸಿ','Advances recorded':'ದಾಖಲಿಸಿದ ಮುಂಗಡಗಳು',
  'Offline':'ಆಫ್‌ಲೈನ್','Save offline draft':'ಆಫ್‌ಲೈನ್ ಕರಡು ಉಳಿಸಿ','Save offline drafts':'ಆಫ್‌ಲೈನ್ ಕರಡುಗಳನ್ನು ಉಳಿಸಿ',
  'Pending attendance drafts':'ಬಾಕಿ ಹಾಜರಾತಿ ಕರಡುಗಳು','Sync drafts':'ಕರಡುಗಳನ್ನು ಸಿಂಕ್ ಮಾಡಿ',
  'Syncing attendance…':'ಹಾಜರಾತಿ ಸಿಂಕ್ ಆಗುತ್ತಿದೆ…','Waiting for server confirmation':'ಸರ್ವರ್ ದೃಢೀಕರಣಕ್ಕಾಗಿ ಕಾಯುತ್ತಿದೆ',
  'Discard draft':'ಕರಡು ಅಳಿಸಿ','Connect to record a payment.':'ಪಾವತಿ ದಾಖಲಿಸಲು ಸಂಪರ್ಕಿಸಿ.',
  'Removed':'ತೆಗೆದುಹಾಕಲಾಗಿದೆ','Removed employees':'ತೆಗೆದುಹಾಕಿದ ಕಾರ್ಮಿಕರು',
  'Remove employee':'ಕಾರ್ಮಿಕರನ್ನು ತೆಗೆದುಹಾಕಿ','Restore employee':'ಕಾರ್ಮಿಕರನ್ನು ಮರುಸೇರಿಸಿ',
  'Remove this employee from active lists? Their records will remain available.':'ಈ ಕಾರ್ಮಿಕರನ್ನು ಸಕ್ರಿಯ ಪಟ್ಟಿಯಿಂದ ತೆಗೆದುಹಾಕಬೇಕೇ? ಅವರ ದಾಖಲೆಗಳು ಲಭ್ಯವಿರುತ್ತವೆ.',
  'Restore this employee?':'ಈ ಕಾರ್ಮಿಕರನ್ನು ಮರುಸೇರಿಸಬೇಕೇ?', 'Edit attendance':'ಹಾಜರಾತಿ ತಿದ್ದಿ',
  'Edit payment':'ಪಾವತಿ ತಿದ್ದಿ','Corrected':'ತಿದ್ದಲಾಗಿದೆ','Save correction':'ತಿದ್ದುಪಡಿ ಉಳಿಸಿ',
  'Balance before replacement':'ಬದಲಿ ಪಾವತಿಗೆ ಮುನ್ನದ ಬಾಕಿ','Replaces receipt':'ಈ ರಸೀದಿಗೆ ಬದಲಿ','Replacement receipt':'ಬದಲಿ ರಸೀದಿ',
  'This worker already has a session that overlaps these times.':'ಈ ಸಮಯದಲ್ಲಿ ಕಾರ್ಮಿಕರ ಮತ್ತೊಂದು ಕೆಲಸದ ಅವಧಿ ಇದೆ.',
}

void i18n.use(initReactI18next).init({
  lng: localStorage.getItem('agriledger-language') ?? 'en',
  fallbackLng: 'en', keySeparator: false, nsSeparator: false,
  interpolation: { escapeValue: false },
  resources: { en: { translation: {} }, kn: { translation: kn } },
})
i18n.on('languageChanged', (language) => {
  document.documentElement.lang = language
  localStorage.setItem('agriledger-language', language)
})
document.documentElement.lang = i18n.language || 'en'
export default i18n
