/**
 * Indian states and union territories with their main cities, for the
 * rider's address. State first, then the cities of that state — a typed
 * "Bengaluru, Karnatka" is what the free-text boxes were collecting.
 *
 * The list is deliberately the larger towns, not every village: the rider
 * is reached at a city address, and a town that is missing can be added
 * here in one line. Names are the common English spellings the desk uses.
 */
export const INDIA_PLACES: ReadonlyArray<{ state: string; cities: readonly string[] }> = [
  { state: 'Andhra Pradesh', cities: ['Visakhapatnam', 'Vijayawada', 'Guntur', 'Nellore', 'Kurnool', 'Tirupati', 'Rajahmundry', 'Kakinada', 'Kadapa', 'Anantapur'] },
  { state: 'Arunachal Pradesh', cities: ['Itanagar', 'Naharlagun', 'Pasighat', 'Tawang'] },
  { state: 'Assam', cities: ['Guwahati', 'Silchar', 'Dibrugarh', 'Jorhat', 'Nagaon', 'Tinsukia', 'Tezpur'] },
  { state: 'Bihar', cities: ['Patna', 'Gaya', 'Bhagalpur', 'Muzaffarpur', 'Darbhanga', 'Purnia', 'Bihar Sharif', 'Arrah'] },
  { state: 'Chhattisgarh', cities: ['Raipur', 'Bhilai', 'Bilaspur', 'Korba', 'Durg', 'Rajnandgaon'] },
  { state: 'Goa', cities: ['Panaji', 'Margao', 'Vasco da Gama', 'Mapusa', 'Ponda'] },
  { state: 'Gujarat', cities: ['Ahmedabad', 'Surat', 'Vadodara', 'Rajkot', 'Bhavnagar', 'Jamnagar', 'Gandhinagar', 'Junagadh', 'Anand', 'Navsari'] },
  { state: 'Haryana', cities: ['Gurugram', 'Faridabad', 'Panipat', 'Ambala', 'Yamunanagar', 'Rohtak', 'Hisar', 'Karnal', 'Sonipat', 'Panchkula'] },
  { state: 'Himachal Pradesh', cities: ['Shimla', 'Dharamshala', 'Solan', 'Mandi', 'Kullu', 'Baddi'] },
  { state: 'Jharkhand', cities: ['Ranchi', 'Jamshedpur', 'Dhanbad', 'Bokaro Steel City', 'Deoghar', 'Hazaribagh'] },
  { state: 'Karnataka', cities: ['Bengaluru', 'Mysuru', 'Hubballi', 'Dharwad', 'Mangaluru', 'Belagavi', 'Kalaburagi', 'Davanagere', 'Ballari', 'Shivamogga', 'Tumakuru', 'Udupi', 'Hassan', 'Mandya', 'Hosur Road'] },
  { state: 'Kerala', cities: ['Thiruvananthapuram', 'Kochi', 'Kozhikode', 'Thrissur', 'Kollam', 'Kannur', 'Alappuzha', 'Palakkad', 'Malappuram'] },
  { state: 'Madhya Pradesh', cities: ['Bhopal', 'Indore', 'Jabalpur', 'Gwalior', 'Ujjain', 'Sagar', 'Dewas', 'Satna', 'Ratlam'] },
  { state: 'Maharashtra', cities: ['Mumbai', 'Pune', 'Nagpur', 'Thane', 'Nashik', 'Aurangabad', 'Solapur', 'Kolhapur', 'Navi Mumbai', 'Amravati', 'Sangli', 'Jalgaon', 'Akola'] },
  { state: 'Manipur', cities: ['Imphal', 'Thoubal', 'Churachandpur'] },
  { state: 'Meghalaya', cities: ['Shillong', 'Tura', 'Jowai'] },
  { state: 'Mizoram', cities: ['Aizawl', 'Lunglei', 'Champhai'] },
  { state: 'Nagaland', cities: ['Kohima', 'Dimapur', 'Mokokchung'] },
  { state: 'Odisha', cities: ['Bhubaneswar', 'Cuttack', 'Rourkela', 'Berhampur', 'Sambalpur', 'Puri', 'Balasore'] },
  { state: 'Punjab', cities: ['Ludhiana', 'Amritsar', 'Jalandhar', 'Patiala', 'Bathinda', 'Mohali', 'Hoshiarpur', 'Pathankot'] },
  { state: 'Rajasthan', cities: ['Jaipur', 'Jodhpur', 'Udaipur', 'Kota', 'Ajmer', 'Bikaner', 'Alwar', 'Bhilwara', 'Sikar'] },
  { state: 'Sikkim', cities: ['Gangtok', 'Namchi', 'Gyalshing'] },
  { state: 'Tamil Nadu', cities: ['Chennai', 'Coimbatore', 'Madurai', 'Tiruchirappalli', 'Salem', 'Tirunelveli', 'Tiruppur', 'Vellore', 'Erode', 'Thoothukudi', 'Hosur', 'Krishnagiri'] },
  { state: 'Telangana', cities: ['Hyderabad', 'Warangal', 'Nizamabad', 'Karimnagar', 'Khammam', 'Secunderabad', 'Ramagundam'] },
  { state: 'Tripura', cities: ['Agartala', 'Udaipur', 'Dharmanagar'] },
  { state: 'Uttar Pradesh', cities: ['Lucknow', 'Kanpur', 'Ghaziabad', 'Agra', 'Varanasi', 'Meerut', 'Prayagraj', 'Noida', 'Bareilly', 'Aligarh', 'Moradabad', 'Gorakhpur', 'Mathura'] },
  { state: 'Uttarakhand', cities: ['Dehradun', 'Haridwar', 'Roorkee', 'Haldwani', 'Rudrapur', 'Rishikesh'] },
  { state: 'West Bengal', cities: ['Kolkata', 'Howrah', 'Durgapur', 'Asansol', 'Siliguri', 'Bardhaman', 'Kharagpur', 'Haldia'] },
  { state: 'Andaman and Nicobar Islands', cities: ['Port Blair'] },
  { state: 'Chandigarh', cities: ['Chandigarh'] },
  { state: 'Dadra and Nagar Haveli and Daman and Diu', cities: ['Silvassa', 'Daman', 'Diu'] },
  { state: 'Delhi', cities: ['New Delhi', 'Delhi', 'Dwarka', 'Rohini', 'Saket', 'Karol Bagh'] },
  { state: 'Jammu and Kashmir', cities: ['Srinagar', 'Jammu', 'Anantnag', 'Baramulla', 'Udhampur'] },
  { state: 'Ladakh', cities: ['Leh', 'Kargil'] },
  { state: 'Lakshadweep', cities: ['Kavaratti'] },
  { state: 'Puducherry', cities: ['Puducherry', 'Karaikal', 'Mahe', 'Yanam'] },
];

export const INDIA_STATES: readonly string[] = INDIA_PLACES.map((p) => p.state);

/** The cities of one state, or none when the state is unknown or not yet picked. */
export function citiesOf(state: string | undefined | null): readonly string[] {
  return INDIA_PLACES.find((p) => p.state === state)?.cities ?? [];
}

/** Older or alternate spellings an address may use, to the name the lists above use. */
const STATE_ALIASES: Readonly<Record<string, string>> = {
  Orissa: 'Odisha',
  Pondicherry: 'Puducherry',
  Uttaranchal: 'Uttarakhand',
};
const CITY_ALIASES: Readonly<Record<string, string>> = {
  Bangalore: 'Bengaluru',
  Mysore: 'Mysuru',
  Mangalore: 'Mangaluru',
  Hubli: 'Hubballi',
  Belgaum: 'Belagavi',
  Gulbarga: 'Kalaburagi',
  Bellary: 'Ballari',
  Shimoga: 'Shivamogga',
  Tumkur: 'Tumakuru',
  Bombay: 'Mumbai',
  Poona: 'Pune',
  Calcutta: 'Kolkata',
  Madras: 'Chennai',
  Gurgaon: 'Gurugram',
  Trivandrum: 'Thiruvananthapuram',
  Cochin: 'Kochi',
  Calicut: 'Kozhikode',
  Baroda: 'Vadodara',
  Vizag: 'Visakhapatnam',
  Pondicherry: 'Puducherry',
};

/** Where `name` last appears in `text` as whole words, ignoring case; -1 when it does not. */
function lastIndexOfWords(text: string, name: string): number {
  const escaped = name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&').replace(/\s+/g, '\\s+');
  const re = new RegExp(`(?<![A-Za-z])${escaped}(?![A-Za-z])`, 'gi');
  let last = -1;
  for (let m = re.exec(text); m; m = re.exec(text)) last = m.index;
  return last;
}

/**
 * The one of `names` (and their aliases) that appears latest in `text` —
 * an Indian address runs from the house out to the state, so the later a
 * name sits, the wider the place it names. A tie goes to the longer name.
 */
function latest(text: string, names: readonly string[], aliases: Readonly<Record<string, string>>): string | undefined {
  let best: { name: string; at: number; len: number } | undefined;
  const consider = (spelling: string, name: string) => {
    if (!names.includes(name)) return;
    const at = lastIndexOfWords(text, spelling);
    if (at < 0) return;
    if (!best || at > best.at || (at === best.at && spelling.length > best.len)) {
      best = { name, at, len: spelling.length };
    }
  };
  for (const name of names) consider(name, name);
  for (const [spelling, name] of Object.entries(aliases)) consider(spelling, name);
  return best?.name;
}

/**
 * The state, city and PIN code an address names, each only when it can be
 * matched to the lists above: a value the pickers cannot show is left out
 * rather than guessed. A city found without its state brings the state when
 * only one state has a city of that name.
 */
export function placeFromAddress(address: string | null | undefined): {
  state?: string;
  city?: string;
  pinCode?: string;
} {
  const text = (address ?? '').trim();
  if (!text) return {};
  const pins = text.match(/(?<!\d)[1-9]\d{5}(?!\d)/g);
  const pinCode = pins ? pins[pins.length - 1] : undefined;

  let state = latest(text, INDIA_STATES, STATE_ALIASES);
  let city = state ? latest(text, citiesOf(state), CITY_ALIASES) : undefined;
  if (!state) {
    const found = INDIA_PLACES.map((p) => ({ state: p.state, city: latest(text, p.cities, CITY_ALIASES) })).filter(
      (p) => p.city,
    );
    if (found.length === 1) ({ state, city } = found[0]);
  }
  return {
    ...(state ? { state } : {}),
    ...(city ? { city } : {}),
    ...(pinCode ? { pinCode } : {}),
  };
}
