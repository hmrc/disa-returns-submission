/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.disareturnssubmission.models.enums

import play.api.libs.json.Format

enum IsaType(val value: String) extends WireValue {
  case CASH extends IsaType("Cash")
  case STOCKS_AND_SHARES extends IsaType("Stocks and Shares")
  case INNOVATIVE_FINANCE extends IsaType("Innovative Finance")
  case LIFETIME extends IsaType("Lifetime")
}
object IsaType {
  given Format[IsaType] = EnumFormat.withValue(IsaType.values)
}

enum IsaClosureReason(val value: String) extends WireValue {
  case CANCELLED extends IsaClosureReason("Cancelled")
  case CLOSED extends IsaClosureReason("Closed")
  case VOID extends IsaClosureReason("Void")
}
object IsaClosureReason {
  given Format[IsaClosureReason] = EnumFormat.withValue(IsaClosureReason.values)
}

enum LisaClosureReason(val value: String) extends WireValue {
  case CANCELLED extends LisaClosureReason("Cancelled")
  case CLOSED extends LisaClosureReason("Closed")
  case VOID extends LisaClosureReason("Void")
  case TRANSFERRED_IN_FULL extends LisaClosureReason("Transferred in full")
  case ALL_FUNDS_WITHDRAWN extends LisaClosureReason("All funds withdrawn")
}
object LisaClosureReason {
  given Format[LisaClosureReason] = EnumFormat.withValue(LisaClosureReason.values)
}
