import type { SearchResponse } from './types'
type MockFixture=Pick<SearchResponse,'results'|'answerable'|'answer'>
export const mockFixtures:Record<string,MockFixture>={
'임금 체불':{answerable:true,answer:'근로기준법 제43조는 임금을 통화로 근로자에게 직접 전액 지급하고, 매월 1회 이상 일정한 날짜에 지급하도록 정합니다. 퇴직한 경우에는 근로기준법 제36조에 따라 지급 사유가 발생한 때부터 14일 이내에 임금 등 금품을 지급해야 합니다.',results:[
{lawName:'근로기준법',articleNo:'43',articleTitle:'임금 지급',snippet:'제43조(임금 지급) 임금은 통화로 직접 근로자에게 그 전액을 지급하여야 한다. 임금은 매월 1회 이상 일정한 날짜를 정하여 지급하여야 한다.',sourceUrl:'https://www.law.go.kr/법령/근로기준법/제43조',score:.92},
{lawName:'근로기준법',articleNo:'36',articleTitle:'금품 청산',snippet:'제36조(금품 청산) 사용자는 근로자가 퇴직한 경우 지급 사유가 발생한 때부터 14일 이내에 임금 등 모든 금품을 지급하여야 한다.',sourceUrl:'https://www.law.go.kr/법령/근로기준법/제36조',score:.84}]},
'개인정보 무단 공개':{answerable:true,answer:'개인정보 보호법 제17조는 정보주체의 동의를 받은 경우 등 법률이 정한 범위에서 개인정보를 제3자에게 제공할 수 있다고 정합니다. 개인정보 보호법 제18조는 정해진 범위를 초과한 이용이나 제3자 제공을 제한합니다.',results:[
{lawName:'개인정보 보호법',articleNo:'17',articleTitle:'개인정보의 제공',snippet:'제17조(개인정보의 제공) 개인정보처리자는 정보주체의 동의를 받은 경우 등 법률이 정한 범위에서 개인정보를 제3자에게 제공할 수 있다.',sourceUrl:'https://www.law.go.kr/법령/개인정보보호법/제17조',score:.91},
{lawName:'개인정보 보호법',articleNo:'18',articleTitle:'개인정보의 목적 외 이용ㆍ제공 제한',snippet:'제18조(개인정보의 목적 외 이용ㆍ제공 제한) 개인정보처리자는 정해진 범위를 초과하여 이용하거나 제3자에게 제공하여서는 아니 된다.',sourceUrl:'https://www.law.go.kr/법령/개인정보보호법/제18조',score:.87}]},
'스토킹':{answerable:false,results:[
{lawName:'스토킹범죄의 처벌 등에 관한 법률',articleNo:'18',articleTitle:'스토킹범죄',snippet:'제18조(스토킹범죄) 스토킹범죄를 저지른 사람은 3년 이하의 징역 또는 3천만원 이하의 벌금에 처한다.',sourceUrl:'https://www.law.go.kr/법령/스토킹범죄의처벌등에관한법률/제18조',score:.94},
{lawName:'스토킹범죄의 처벌 등에 관한 법률',articleNo:'9',articleTitle:'스토킹행위자에 대한 잠정조치',snippet:'제9조(스토킹행위자에 대한 잠정조치) 법원은 피해자 보호를 위하여 접근 금지 등의 잠정조치를 할 수 있다.',sourceUrl:'https://www.law.go.kr/법령/스토킹범죄의처벌등에관한법률/제9조',score:.82}]},
'전세보증금 미반환':{answerable:true,answer:'주택임대차보호법 제3조의2는 대항요건과 확정일자를 갖춘 임차인에게 경매 또는 공매 시 후순위권리자보다 우선하여 보증금을 변제받을 권리를 둡니다. 임대차 종료 후 보증금이 반환되지 않은 경우에는 주택임대차보호법 제3조의3에 따라 관할 법원에 임차권등기명령을 신청할 수 있습니다.',results:[
{lawName:'주택임대차보호법',articleNo:'3의2',articleTitle:'보증금의 회수',snippet:'제3조의2(보증금의 회수) 대항요건과 확정일자를 갖춘 임차인은 경매 또는 공매 시 후순위권리자보다 우선하여 보증금을 변제받을 권리가 있다.',sourceUrl:'https://www.law.go.kr/법령/주택임대차보호법/제3조의2',score:.93},
{lawName:'주택임대차보호법',articleNo:'3의3',articleTitle:'임차권등기명령',snippet:'제3조의3(임차권등기명령) 임대차가 끝난 후 보증금이 반환되지 아니한 경우 임차인은 관할 법원에 임차권등기명령을 신청할 수 있다.',sourceUrl:'https://www.law.go.kr/법령/주택임대차보호법/제3조의3',score:.89}]}
}
