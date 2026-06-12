"use client";

import { useState } from "react";
import { notFound } from "next/navigation";
import { use } from "react";
import GNB from "@/components/layout/GNB";
import Footer from "@/components/layout/Footer";
import ChampionMetaPanel from "@/components/detail/ChampionMetaPanel";
import VideoPlayer from "@/components/detail/VideoPlayer";
import VideoList from "@/components/detail/VideoList";
import { championDetails } from "@/data/mock";

export default function ChampionDetailPage({
  params,
}: {
  params: Promise<{ id: string }>;
}) {
  // hooks는 조건부 분기(notFound throw)보다 먼저 호출되어야 한다
  const [selectedIndex, setSelectedIndex] = useState(0);

  const { id } = use(params);
  const detail = championDetails[id];

  if (!detail) notFound();

  // 백엔드 연동 시 영상 없는 챔피언(videos: [])이 올 수 있다 — undefined 접근 방지
  const currentVideo = detail.videos[selectedIndex] ?? detail.videos[0];

  return (
    <>
      <GNB />
      <main className="pt-20 pb-12 px-6 md:px-8 flex-1 max-w-[1440px] mx-auto w-full">
        <div className="grid grid-cols-12 gap-6 lg:gap-8">
          {/* Left: Meta Panel */}
          <div className="col-span-12 lg:col-span-4">
            <ChampionMetaPanel meta={detail.championMeta} />
          </div>

          {/* Right: Video + Leaderboard */}
          <div className="col-span-12 lg:col-span-8 space-y-6">
            {currentVideo ? (
              <>
                <VideoPlayer
                  video={currentVideo}
                  championName={detail.championMeta.championNameKo}
                />
                <VideoList
                  videos={detail.videos}
                  selectedIndex={selectedIndex}
                  onSelect={setSelectedIndex}
                />
              </>
            ) : (
              <div className="aspect-video rounded-xl bg-surface-container border border-white/5 flex items-center justify-center">
                <p className="text-on-surface-variant text-sm">
                  영상 준비중입니다.
                </p>
              </div>
            )}
          </div>
        </div>
      </main>
      <Footer />
    </>
  );
}
